package uk.co.crimecraft.crimeserveressentials.permission;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.context.ContextChain;
import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandResultCallback;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.execution.ExecutionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class QuestCommandAuthorityTest {
    private MinecraftServer server;
    private Commands commands;
    private ServerPlayer player;
    private ServerLevel level;
    private net.minecraft.world.entity.Entity replacement;
    private CommandSource output;
    private CommandDispatcher<CommandSourceStack> dispatcher;
    private IEventBus bus;
    private final Set<String> grants = new HashSet<>();
    private final AtomicInteger ran = new AtomicInteger();

    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }

    @BeforeEach void setup() {
        var owner = Thread.currentThread();
        server = mock(MinecraftServer.class);
        when(server.isSameThread()).thenAnswer(call -> Thread.currentThread() == owner);
        when(server.getProfiler()).thenReturn(InactiveProfiler.INSTANCE);
        when(server.getGameRules()).thenReturn(new GameRules());
        commands = mock(Commands.class);
        dispatcher = new CommandDispatcher<>();
        when(server.getCommands()).thenReturn(commands);
        when(commands.getDispatcher()).thenReturn(dispatcher);
        player = mock(ServerPlayer.class);
        var id = UUID.randomUUID();
        when(player.getUUID()).thenReturn(id);
        when(player.getGameProfile()).thenReturn(new GameProfile(id, "QuestTester"));
        when(player.getName()).thenReturn(Component.literal("QuestTester"));
        when(player.getDisplayName()).thenReturn(Component.literal("QuestTester"));
        when(player.blockPosition()).thenReturn(new BlockPos(3, 64, 8));
        level = mock(ServerLevel.class);
        replacement = mock(net.minecraft.world.entity.Entity.class);
        when(replacement.getName()).thenReturn(Component.literal("Replacement"));
        when(replacement.getDisplayName()).thenReturn(Component.literal("Replacement"));
        output = mock(CommandSource.class);
        when(output.acceptsSuccess()).thenReturn(true);
        when(output.acceptsFailure()).thenReturn(true);
        var permissions = mock(PermissionService.class);
        when(permissions.has(eq(player), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        when(permissions.has(eq(id), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        when(permissions.hasCommand(eq(id), anyString(), anyString())).thenAnswer(call -> {
            String root = call.getArgument(1), path = call.getArgument(2);
            while (true) {
                if (grants.contains(CommandGate.node(path))) return true;
                if (path.equals(root)) return false;
                path = path.substring(0, path.lastIndexOf('.'));
            }
        });
        bus = BusBuilder.builder().build();
        CommandGate.register(permissions, bus);
        dispatcher.register(Commands.literal("sensitive").requires(source -> source.hasPermission(2))
                .executes(context -> ran.incrementAndGet()));
        dispatcher.register(Commands.literal("minecraft:tp").requires(source -> source.hasPermission(2))
                .executes(context -> ran.incrementAndGet()));
    }

    @AfterEach void cleanup() { bus.post(new ServerStoppedEvent(server)); }

    private CommandSourceStack source(int permission) {
        return new CommandSourceStack(output, new Vec3(3, 64, 8), new Vec2(10, 20), level,
                permission, "QuestTester", Component.literal("QuestTester"), server, player);
    }

    private CommandSourceStack commandBlock(int permission) {
        return new CommandSourceStack(mock(net.minecraft.world.level.BaseCommandBlock.class),
                new Vec3(3, 64, 8), Vec2.ZERO, level, permission, "CommandBlock",
                Component.literal("CommandBlock"), server, null);
    }

    /** Use the transformed CSE entry checks and native Minecraft queue, without unstarted LP listeners. */
    private void execute(String input, CommandSourceStack source) {
        try {
            var authorize = Arrays.stream(Commands.class.getDeclaredMethods())
                    .filter(method -> method.getName().contains("cse$authorizeCommand")).findFirst().orElseThrow();
            authorize.setAccessible(true);
            @SuppressWarnings("unchecked") var parsed = (ParseResults<CommandSourceStack>) authorize.invoke(commands, dispatcher.parse(input, source));
            var finish = Commands.class.getDeclaredMethod("finishParsing", ParseResults.class, String.class, CommandSourceStack.class);
            finish.setAccessible(true);
            @SuppressWarnings("unchecked") var chain = (ContextChain<CommandSourceStack>) finish.invoke(null, parsed, input, parsed.getContext().getSource());
            if (chain != null) Commands.executeCommandInContext(parsed.getContext().getSource(), queue ->
                    ExecutionContext.queueInitialCommandExecution(queue, input, chain, parsed.getContext().getSource(), CommandResultCallback.EMPTY));
        } catch (InvocationTargetException failure) {
            if (!(failure.getCause() instanceof com.mojang.brigadier.exceptions.CommandSyntaxException))
                throw new AssertionError(failure.getCause());
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }

    @Test void rewardRunsWithoutPlayerGrantButNormalOperatorCommandsRemainDenied() {
        var source = source(4);
        execute("minecraft:tp", source);
        assertEquals(0, ran.get());
        var captured = new AtomicReference<CommandSourceStack>();
        QuestCommandAuthority.dispatch(source, reward -> { captured.set(reward); execute("minecraft:tp", reward); });
        assertEquals(1, ran.get());
        assertSame(player, captured.get().getEntity());
        assertSame(level, captured.get().getLevel());
        assertEquals(source.getPosition(), captured.get().getPosition());
        assertEquals(source.getRotation(), captured.get().getRotation());
        assertFalse(QuestCommandAuthority.allows(captured.get()));
        execute("minecraft:tp", source);
        execute("minecraft:tp", captured.get());
        assertEquals(1, ran.get());
        grants.add(CommandGate.node("minecraft:tp"));
        execute("minecraft:tp", source);
        assertEquals(2, ran.get());
        grants.clear(); execute("minecraft:tp", source);
        assertEquals(2, ran.get());
        assertFalse(CommandGate.authorizesPermission(player, "example.command"));
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 4})
    void configuredNativeLevelIsPreservedAndNeverRaisedToFour(int permission) {
        dispatcher.register(Commands.literal("level4").requires(source -> source.hasPermission(4))
                .executes(context -> ran.addAndGet(10)));
        var source = source(permission);
        QuestCommandAuthority.dispatch(source, reward -> {
            assertEquals(source.hasPermission(4), reward.hasPermission(4));
            execute("sensitive", reward);
        });
        QuestCommandAuthority.dispatch(source, reward -> execute("level4", reward));
        assertEquals((permission >= 2 ? 1 : 0) + (permission >= 4 ? 10 : 0), ran.get());
    }

    @Test void rewardTicketSurvivesNestedQueueButDoesNotAuthorizeOtherPlayerSources() {
        var source = source(4); var captured = new AtomicReference<CommandSourceStack>();
        grants.add(CommandGate.node("trigger"));
        dispatcher.register(Commands.literal("trigger").executes(context -> {
            QuestCommandAuthority.dispatch(source, reward -> {
                captured.set(reward); execute("sensitive", reward);
            });
            assertTrue(QuestCommandAuthority.allows(captured.get()));
            execute("sensitive", source); // Same thread/queue, but this is ordinary player input.
            return 1;
        }));
        execute("trigger", source);
        assertEquals(1, ran.get());
        assertFalse(QuestCommandAuthority.allows(captured.get()));
        execute("sensitive", source); execute("sensitive", captured.get());
        assertEquals(1, ran.get());
    }

    @Test void executeSourceReplacementKeepsRewardAuthorityAndExpiredPlayerProvenance() {
        dispatcher.register(Commands.literal("execute").then(Commands.literal("replace")
                .redirect(dispatcher.getRoot(), context -> context.getSource().withEntity(replacement))));
        var captured = new AtomicReference<CommandSourceStack>();
        QuestCommandAuthority.dispatch(source(2), reward -> {
            captured.set(reward.withEntity(replacement)); execute("execute replace sensitive", reward);
        });
        assertEquals(1, ran.get());
        var expired = captured.get();
        assertFalse(QuestCommandAuthority.allows(expired));
        assertFalse(CommandGate.check(expired, "sensitive", dispatcher.parse("sensitive", expired).getContext().build("sensitive")));
        execute("execute replace sensitive", source(4));
        assertEquals(1, ran.get());
    }

    @Test void cachedFunctionBodyUsesRewardSourceWithoutLeakingAfterQueueClosure() {
        var cached = dispatcher.parse("sensitive", source(4));
        var chain = ContextChain.tryFlatten(cached.getContext().build("sensitive")).orElseThrow();
        var captured = new AtomicReference<CommandSourceStack>();
        QuestCommandAuthority.dispatch(source(2), reward -> {
            captured.set(reward);
            Commands.executeCommandInContext(reward, queue -> ExecutionContext.queueInitialCommandExecution(
                    queue, "sensitive", chain, reward.withEntity(replacement), CommandResultCallback.EMPTY));
        });
        assertEquals(1, ran.get());
        Commands.executeCommandInContext(captured.get(), queue -> ExecutionContext.queueInitialCommandExecution(
                queue, "sensitive", chain, captured.get(), CommandResultCallback.EMPTY));
        assertEquals(1, ran.get());
    }

    @Test void rejectedAndExceptionalDispatchesRevokeTheirTicket() {
        var captured = new AtomicReference<CommandSourceStack>();
        assertThrows(IllegalStateException.class, () -> QuestCommandAuthority.dispatch(source(2), reward -> {
            captured.set(reward); throw new IllegalStateException("cancelled before queueing");
        }));
        assertFalse(QuestCommandAuthority.allows(captured.get()));
        var failedQueue = new AtomicReference<CommandSourceStack>();
        assertThrows(IllegalStateException.class, () -> QuestCommandAuthority.dispatch(source(2), reward -> {
            failedQueue.set(reward);
            Commands.executeCommandInContext(reward, queue -> { throw new IllegalStateException("failed queue setup"); });
        }));
        assertFalse(QuestCommandAuthority.allows(failedQueue.get()));
        QuestCommandAuthority.dispatch(source(0), reward -> { captured.set(reward); execute("sensitive", reward); });
        assertEquals(0, ran.get()); assertFalse(QuestCommandAuthority.allows(captured.get()));
    }

    @Test void rewardAuthorityDoesNotCrossThreadsOrChangeNormalVisibilityOrFeatures() {
        var source = source(2);
        var root = dispatcher.getRoot().getChild("sensitive");
        QuestCommandAuthority.dispatch(source, reward -> {
            assertTrue(CommandGate.canUse(root, reward));
            assertFalse(CommandGate.canUse(root, source));
            assertFalse(CommandGate.allowsRoot(source, "sensitive"));
            assertFalse(CommandGate.authorizesPermission(player, "example.command"));
            assertFalse(CommandGate.authorizesPermission(player, "example.bypass"));
            assertFalse(CommandGate.authorizesModPermission(player, "worldedit", "worldedit.wand"));
            assertFalse(CompletableFuture.supplyAsync(() -> QuestCommandAuthority.allows(reward)).join());
            CompletableFuture.runAsync(() -> QuestCommandAuthority.dispatch(source, candidate -> assertSame(source, candidate))).join();
        });
        assertFalse(CommandGate.allowsRoot(source, "sensitive"));
    }

    @Test void copiedSourceDelegatesOutputAndNestedFailureDoesNotRevokeOuterReward() {
        when(output.shouldInformAdmins()).thenReturn(true);
        QuestCommandAuthority.dispatch(source(2), outer -> {
            var inner = new AtomicReference<CommandSourceStack>();
            assertThrows(IllegalStateException.class, () -> QuestCommandAuthority.dispatch(source(2), reward -> {
                inner.set(reward); throw new IllegalStateException("inner failure");
            }));
            assertFalse(QuestCommandAuthority.allows(inner.get()));
            assertTrue(QuestCommandAuthority.allows(outer));
            assertTrue(outer.source.acceptsSuccess()); assertTrue(outer.source.acceptsFailure());
            assertTrue(outer.source.shouldInformAdmins());
            var message = Component.literal("reward output"); outer.source.sendSystemMessage(message);
            verify(output).sendSystemMessage(message);
            execute("sensitive", outer);
        });
        assertEquals(1, ran.get());
    }

    @Test void rewardRetainsNativeGameplayPredicatesAndDoesNotGrantProtectedFeatures() {
        dispatcher.register(Commands.literal("disabled").requires(source -> false).executes(context -> ran.incrementAndGet()));
        QuestCommandAuthority.dispatch(source(4), reward -> {
            execute("disabled", reward);
            assertFalse(CommandGate.authorizesPermission(player, Permissions.PREFIX + "tags.vip"));
            assertFalse(CommandGate.authorizesPermission(player, Permissions.PREFIX + "vanish.see"));
            assertFalse(CommandGate.authorizesPermission(player, "example.exempt"));
        });
        assertEquals(0, ran.get());
    }

    @Test void commandBlocksRetainNativeAuthorityWithoutReceivingPlayerOrRewardGrants() {
        var block = commandBlock(2);
        execute("minecraft:tp", block);
        assertEquals(1, ran.get());
        execute("minecraft:tp", commandBlock(0));
        assertEquals(1, ran.get());
        assertFalse(QuestCommandAuthority.allows(block));
        QuestCommandAuthority.dispatch(block, candidate -> assertSame(block, candidate));
        assertFalse(new PermissionService().has(block, Permissions.PREFIX + "audit.rollback"));
        execute("minecraft:tp", source(4));
        assertEquals(1, ran.get());
    }

    @Test void playerCannotLaunderCommandsThroughACommandBlockSource() {
        var block = commandBlock(2);
        dispatcher.register(Commands.literal("execute").then(Commands.literal("asblock")
                .redirect(dispatcher.getRoot(), context -> block)));
        grants.add(CommandGate.node("execute"));
        execute("execute asblock sensitive", source(4));
        assertEquals(0, ran.get());
        grants.add(CommandGate.node("sensitive"));
        execute("execute asblock sensitive", source(4));
        assertEquals(1, ran.get());
        grants.clear();
        execute("execute asblock sensitive", source(4));
        assertEquals(1, ran.get());
    }

    private com.mojang.brigadier.tree.CommandNode<CommandSourceStack> registerRealFtbCommands() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(net.neoforged.fml.ModList.get().isLoaded("ftbquests"), "Optional FTB integration dependencies absent");
        var type = Class.forName("dev.ftb.mods.ftbquests.command.FTBQuestsCommands");
        assertTrue(Arrays.stream(type.getDeclaredMethods()).anyMatch(method -> method.getName().contains("cse$progressAutomation")));
        type.getMethod("register", CommandDispatcher.class).invoke(null, dispatcher);
        return dispatcher.getRoot().getChild("ftbquests");
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void realFtbProgressRegistrationAcceptsTheOriginalKeycardCommandFromBlocksAndMinecarts(boolean minecart) throws Exception {
        var root = registerRealFtbCommands();
        var block = commandBlock(2);
        if (minecart) {
            var entity = mock(net.minecraft.world.entity.vehicle.MinecartCommandBlock.class);
            when(entity.getName()).thenReturn(Component.literal("Command cart"));
            when(entity.getDisplayName()).thenReturn(Component.literal("Command cart"));
            block = block.withEntity(entity);
        }
        assertTrue(root.getChild("change_progress").canUse(block));
        String input = "ftbquests change_progress @p[nbt={SelectedItem:{id:\"crimeadditions:green_keycard\"}}] complete 69C7DDD2036E043A";
        var parsed = dispatcher.parse(input, block);
        assertFalse(parsed.getReader().canRead(), parsed.getReader().getRemaining());
        assertTrue(parsed.getExceptions().isEmpty());
        assertNotNull(parsed.getContext().build(input).getCommand());
        assertTrue(CommandGate.check(block, input, parsed.getContext().build(input)));
        assertFalse(QuestCommandAuthority.allows(block));
    }

    @ParameterizedTest @ValueSource(ints = {0, 1})
    void realFtbProgressRegistrationRejectsLowPermissionCommandBlocks(int permission) throws Exception {
        var root = registerRealFtbCommands();
        assertFalse(root.getChild("change_progress").canUse(commandBlock(permission)));
    }

    @Test void realFtbProgressRegistrationPreservesFtb37NativeEditorPermissions() throws Exception {
        var root = registerRealFtbCommands();
        var nativePermission = Class.forName("dev.ftb.mods.ftbquests.integration.PermissionsHelper")
                .getMethod("hasEditorPermission", CommandSourceStack.class);
        var unknown = new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, level,
                4, "Other mod", Component.literal("Other mod"), server, null);
        var console = new CommandSourceStack(server, Vec3.ZERO, Vec2.ZERO, level,
                4, "Server", Component.literal("Server"), server, null);
        // .37 now accepts native level-2 sources without requiring a player entity.
        // The adapter must preserve that upstream permission decision for all editor commands.
        for (var candidate : java.util.List.of(unknown, console, commandBlock(2),
                commandBlock(2).withEntity(replacement), source(2), commandBlock(1))) {
            var expected = nativePermission.invoke(null, candidate);
            for (String name : java.util.List.of("change_progress", "editing_mode", "locked", "reload")) {
                var node = root.getChild(name); assertNotNull(node, name);
                assertEquals(expected, node.canUse(candidate), "Native .37 permission changed: " + name);
            }
        }
        var block = commandBlock(2);
        assertTrue(CompletableFuture.supplyAsync(() -> root.getChild("change_progress").canUse(block)).join(),
                "FTB .37's native level-2 source permission remains available");
    }
    @Test void realFtbProgressRegistrationPreservesPlayerGrantsAndPreventsSourceLaundering() throws Exception {
        var root = registerRealFtbCommands();
        var playerSource = source(2);
        assertTrue(root.getChild("change_progress").canUse(playerSource));
        String input = "ftbquests change_progress @p complete 69C7DDD2036E043A";
        var context = dispatcher.parse(input, playerSource).getContext().build(input);
        assertFalse(CommandGate.check(playerSource, input, context));
        grants.add(CommandGate.node("ftbquests"));
        assertTrue(CommandGate.check(playerSource, input, context));
        grants.clear(); assertFalse(CommandGate.check(playerSource, input, context));
        var block = commandBlock(2);
        dispatcher.register(Commands.literal("execute").then(Commands.literal("asblock")
                .redirect(dispatcher.getRoot(), command -> block)));
        grants.add(CommandGate.node("execute"));
        String nested = "execute asblock " + input;
        var parsed = dispatcher.parse(nested, source(4));
        assertFalse(CommandGate.check(source(4), nested, parsed.getContext().build(nested)));
        CommandGate.runQueue(source(4), () -> assertFalse(CommandGate.check(block, input, dispatcher.parse(input, block).getContext().build(input))));
    }

    @ParameterizedTest @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void actualFtbClaimUsesOnlyItsConfiguredCommandSourceIncludingCommandBlockTriggers(boolean silent, boolean commandBlockTrigger) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(net.neoforged.fml.ModList.get().isLoaded("ftbquests"), "Optional FTB integration dependencies absent");
        var rewardType = Class.forName("dev.ftb.mods.ftbquests.quest.reward.CommandReward");
        assertTrue(Arrays.stream(rewardType.getDeclaredMethods()).anyMatch(method -> method.getName().contains("cse$questCommand")));
        Object reward = mock(rewardType, CALLS_REAL_METHODS);
        var questType = Class.forName("dev.ftb.mods.ftbquests.quest.Quest");
        var quest = mock(questType);
        var questField = rewardType.getSuperclass().getDeclaredField("quest"); questField.setAccessible(true); questField.set(reward, quest);
        var command = rewardType.getDeclaredField("command"); command.setAccessible(true); command.set(reward, "/minecraft:tp");
        var configured = rewardType.getDeclaredField("permissionLevel"); configured.setAccessible(true); configured.setInt(reward, 2);
        var silentField = rewardType.getDeclaredField("silent"); silentField.setAccessible(true); silentField.setBoolean(reward, silent);
        var serverField = ServerPlayer.class.getField("server"); serverField.setAccessible(true); serverField.set(player, server);
        when(player.createCommandSourceStack()).thenReturn(source(0));
        var apiType = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI");
        var apiMethod = apiType.getMethod("api"); var api = mock(apiMethod.getReturnType());
        var managerMethod = apiMethod.getReturnType().getMethod("getManager"); var manager = mock(managerMethod.getReturnType());
        var captured = new AtomicReference<CommandSourceStack>();
        var feedback = Component.literal("configured reward feedback");
        try (var teams = mockStatic(apiType)) {
            when(apiMethod.invoke(null)).thenReturn(api);
            when(managerMethod.invoke(api)).thenReturn(manager);
            when(managerMethod.getReturnType().getMethod("getTeamForPlayer", ServerPlayer.class).invoke(manager, player)).thenReturn(java.util.Optional.empty());
            doAnswer(call -> {
                CommandSourceStack source = call.getArgument(0); String input = call.getArgument(1);
                assertTrue(QuestCommandAuthority.allows(source)); assertSame(player, source.getEntity());
                assertTrue(source.hasPermission(2)); assertFalse(source.hasPermission(4));
                captured.set(source); execute(input.substring(1), source);
                source.sendSuccess(() -> feedback, false); return null;
            }).when(commands).performPrefixedCommand(any(), anyString());
            if (commandBlockTrigger) {
                // Model the completion endpoint inside Minecraft's real command queue,
                // then invoke the actual transformed FTB CommandReward.claim method.
                dispatcher.register(Commands.literal("ftbquests").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("change_progress").executes(context -> {
                            try { rewardType.getMethod("claim", ServerPlayer.class, boolean.class).invoke(reward, player, false); }
                            catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
                            assertTrue(QuestCommandAuthority.allows(captured.get()), "Queued reward expired before the command-block queue ran it");
                            assertEquals(0, ran.get());
                            return 1;
                        })));
                execute("ftbquests change_progress", commandBlock(2));
            } else rewardType.getMethod("claim", ServerPlayer.class, boolean.class).invoke(reward, player, false);
        }
        assertEquals(1, ran.get());
        verify(output, times(silent ? 0 : 1)).sendSystemMessage(feedback);
        assertFalse(QuestCommandAuthority.allows(captured.get()));
        execute("minecraft:tp", source(4)); assertEquals(1, ran.get());
    }
    @ParameterizedTest @CsvSource({"false,false,false,false", "false,true,false,false", "true,false,false,false", "true,true,false,false",
            "false,false,true,false", "false,true,true,false", "true,false,true,false", "true,true,true,false",
            "false,false,false,true", "false,true,false,true", "true,false,false,true", "true,true,false,true",
            "false,false,true,true", "false,true,true,true", "true,false,true,true", "true,true,true,true"})
    void scheduledFunctionsRetainLivePlayerPermissionsAcrossReloads(boolean tag, boolean reload, boolean allowed, boolean subcommandOnly) throws Exception {
        net.minecraft.server.commands.ScheduleCommand.register(dispatcher);
        var id=net.minecraft.resources.ResourceLocation.parse("review:scheduled");
        var console=new CommandSourceStack(server,Vec3.ZERO,Vec2.ZERO,level,2,"Server",Component.literal("Server"),server,null);
        var function=net.minecraft.commands.functions.CommandFunction.fromLines(id,dispatcher,console,java.util.List.of("sensitive"));
        var library=mock(net.minecraft.server.ServerFunctionLibrary.class);
        when(library.getTag(id)).thenReturn(java.util.List.of(function));
        when(library.getFunction(id)).thenReturn(java.util.Optional.of(function));
        var manager=new net.minecraft.server.ServerFunctionManager(server,library);
        when(server.getFunctions()).thenReturn(manager);
        when(server.createCommandSourceStack()).thenReturn(console);
        var events=new net.minecraft.world.level.timers.TimerQueue<MinecraftServer>(net.minecraft.world.level.timers.TimerCallbacks.SERVER_CALLBACKS);
        var data=mock(net.minecraft.world.level.storage.WorldData.class);
        var overworld=mock(net.minecraft.world.level.storage.ServerLevelData.class);
        when(server.getWorldData()).thenReturn(data);when(data.overworldData()).thenReturn(overworld);
        when(overworld.getScheduledEvents()).thenReturn(events);
        grants.add(CommandGate.node(subcommandOnly ? "schedule.function" : "schedule"));
        execute("sensitive",source(4)); assertEquals(0,ran.get());
        execute("schedule function " + (tag ? "#" : "") + "review:scheduled 1t",source(0));
        assertFalse(events.getEventsIds().isEmpty(),"Native schedule did not enqueue");
        grants.clear(); // Includes revoking schedule before execution; sensitive was never granted.
        if (allowed) grants.add(CommandGate.node("sensitive"));
        if (reload) {
            var saved = events.store();
            assertEquals(player.getUUID(), saved.getCompound(0).getCompound("Callback").getUUID(ScheduledCommandActor.NBT_KEY));
            events = new net.minecraft.world.level.timers.TimerQueue<>(net.minecraft.world.level.timers.TimerCallbacks.SERVER_CALLBACKS,
                    saved.stream().map(value -> new com.mojang.serialization.Dynamic<>(net.minecraft.nbt.NbtOps.INSTANCE, value)));
        }
        if (reload) {
            var restoredEvents = events;
            dispatcher.register(Commands.literal("tick_timer").executes(c -> { restoredEvents.tick(server, 1L); return 1; }));
            execute("tick_timer", commandBlock(2));
        } else events.tick(server,1L);
        assertEquals(allowed ? 1 : 0,ran.get(),"Scheduled function ignored the player's current grants");
    }

    @Test void reviewRewardNativeChecksMustNotInheritAnotherCommandsAuthority() throws Exception {
        var node=new net.neoforged.neoforge.server.permission.nodes.PermissionNode<>("reviewmod","command",
                net.neoforged.neoforge.server.permission.nodes.PermissionTypes.BOOLEAN,(p,id,ctx)->false);
        var handler=mock(net.neoforged.neoforge.server.permission.handler.IPermissionHandler.class);
        when(handler.getRegisteredNodes()).thenReturn(Set.of(node));
        when(handler.getPermission(eq(player),eq(node),any(net.neoforged.neoforge.server.permission.nodes.PermissionDynamicContext[].class))).thenReturn(false);
        var field=net.neoforged.neoforge.server.permission.PermissionAPI.class.getDeclaredField("activeHandler");
        field.setAccessible(true);var previous=field.get(null);field.set(null,handler);
        try {
        dispatcher.register(Commands.literal("restrictedmod").requires(s->
                net.neoforged.neoforge.server.permission.PermissionAPI.getPermission(player,node))
                .executes(c->ran.incrementAndGet()));
        QuestCommandAuthority.dispatch(source(0),reward->execute("restrictedmod",reward));
        assertEquals(0,ran.get(),"Standalone reward should obey the native denied predicate");
        grants.add(CommandGate.node("trigger"));
        dispatcher.register(Commands.literal("trigger").executes(c->{
            QuestCommandAuthority.dispatch(source(0),reward->execute("restrictedmod",reward));
            return 1;
        }));
        execute("trigger",source(0));
        assertEquals(0,ran.get(),"Level-zero reward inherited unrelated trigger command authority");
        } finally {field.set(null,previous);}
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 4})
    void cseCommandRewardsUseConfiguredAuthorityAndKeepFeatureDenials(int permission) {
        var api=mock(net.luckperms.api.LuckPerms.class,RETURNS_DEEP_STUBS);
        var user=mock(net.luckperms.api.model.user.User.class,RETURNS_DEEP_STUBS);
        var options=mock(net.luckperms.api.query.QueryOptions.class);
        var data=mock(net.luckperms.api.cacheddata.CachedPermissionData.class);
        when(api.getUserManager().getUser(player.getUUID())).thenReturn(user);
        when(api.getContextManager().getQueryOptions(user)).thenReturn(java.util.Optional.of(options));
        when(user.getCachedData().getPermissionData(options)).thenReturn(data);
        when(data.checkPermission(anyString())).thenReturn(net.luckperms.api.util.Tristate.UNDEFINED);
        var permissions=new PermissionService(()->api);
        new uk.co.crimecraft.crimeserveressentials.module.utility.TimeCommands(permissions,()->true).register(dispatcher);
        when(server.getAllLevels()).thenReturn(java.util.List.of(level));
        QuestCommandAuthority.dispatch(source(permission),reward->{
            assertTrue(CommandGate.allowsRoot(reward,"day"));
            for (String node : java.util.List.of(Permissions.NICK_COLOR, Permissions.PREFIX + "tags.vip",
                    Permissions.PREFIX + "vanish.see", Permissions.PREFIX + "freeze.bypass", CommandGate.node("day")))
                assertFalse(permissions.has(reward, node), node);
            execute("day",reward);
        });
        verify(level, times(permission >= 2 ? 1 : 0)).setDayTime(1000);
        execute("day",source(4));
        verify(level, times(permission >= 2 ? 1 : 0)).setDayTime(1000);
        assertFalse(permissions.has(player, Permissions.TIME_DAY));
    }

    private Object commandRewardMock(Class<?> commandType) throws Exception {
        var reward = mock(commandType);
        // Exercise FTB .37's real pre-claim hook, with each test controlling the claim body.
        doCallRealMethod().when(reward);
        commandType.getMethod("tryClaim", ServerPlayer.class, boolean.class).invoke(reward, player, false);
        return reward;
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void ftb37RejectedClaimsReleaseReservationsWithoutConsumingReward(boolean eventVeto) throws Exception {
        Assumptions.assumeTrue(net.neoforged.fml.ModList.get().isLoaded("ftbquests"));
        var teamType = Class.forName("dev.ftb.mods.ftbquests.quest.TeamData");
        var rewardType = Class.forName("dev.ftb.mods.ftbquests.quest.reward.Reward");
        var commandType = Class.forName("dev.ftb.mods.ftbquests.quest.reward.CommandReward");
        var team = mock(teamType, CALLS_REAL_METHODS);
        var reward = commandRewardMock(commandType);
        doReturn(false).when(team); teamType.getMethod("isRewardBlocked", rewardType).invoke(team, reward);
        var id = player.getUUID();
        doReturn(false).when(team); teamType.getMethod("isRewardClaimed", UUID.class, rewardType).invoke(team, id, reward);
        var attempts = new AtomicInteger();
        doAnswer(call -> { attempts.incrementAndGet(); return false; }).when(reward);
        commandType.getMethod("claim", ServerPlayer.class, boolean.class).invoke(reward, player, false);
        var preType = Class.forName("dev.ftb.mods.ftbquests.events.ClaimRewardEvent$Pre");
        var eventType = Class.forName("dev.architectury.event.Event");
        var resultType = Class.forName("dev.architectury.event.EventResult");
        var event = preType.getField("EVENT").get(null);
        var listener = mock(preType);
        doReturn(resultType.getMethod("interruptFalse").invoke(null)).when(listener);
        preType.getMethod("onClaim", rewardType, ServerPlayer.class).invoke(listener, reward, player);
        if (eventVeto) eventType.getMethod("register", Object.class).invoke(event, listener);
        try {
            var claim = teamType.getMethod("claimReward", ServerPlayer.class, rewardType, boolean.class, long.class);
            claim.invoke(team, player, reward, false, 1L);
            claim.invoke(team, player, reward, false, 1L);
            assertEquals(eventVeto ? 0 : 2, attempts.get(), "Rejected claim must release its reservation for retry");
            var checked = verify(team, never());
            teamType.getMethod("markRewardAsClaimed", UUID.class, rewardType, long.class).invoke(checked, player.getUUID(), reward, 1L);
        } finally {
            if (eventVeto) eventType.getMethod("unregister", Object.class).invoke(event, listener);
        }
    }

    @Test void ftb37TagRewardAcknowledgesPersistedGrant() throws Exception {
        Assumptions.assumeTrue(net.neoforged.fml.ModList.get().isLoaded("ftbquests"));
        var questType = Class.forName("dev.ftb.mods.ftbquests.quest.Quest");
        var rewardType = Class.forName("uk.co.crimecraft.crimeserveressentials.integration.FtbTagRewards$TagReward");
        var reward = rewardType.getConstructor(long.class, questType).newInstance(42L, mock(questType));
        var grantsType = uk.co.crimecraft.crimeserveressentials.module.chat.QuestTagGrants.class;
        try (var tagGrants = mockStatic(grantsType)) {
            assertEquals(true, rewardType.getMethod("claim", ServerPlayer.class, boolean.class).invoke(reward, player, false));
            tagGrants.verify(() -> uk.co.crimecraft.crimeserveressentials.module.chat.QuestTagGrants.enqueue(player, "vip"));
        }
    }
    @Test void reviewFailedFtbCommandRewardDoesNotConsumeItsClaim() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(net.neoforged.fml.ModList.get().isLoaded("ftbquests"));
        var teamType=Class.forName("dev.ftb.mods.ftbquests.quest.TeamData");
        var rewardType=Class.forName("dev.ftb.mods.ftbquests.quest.reward.Reward");
        var commandType=Class.forName("dev.ftb.mods.ftbquests.quest.reward.CommandReward");
        var team=mock(teamType,CALLS_REAL_METHODS);
        var reward=commandRewardMock(commandType);
        doReturn(false).when(team); teamType.getMethod("isRewardBlocked",rewardType).invoke(team,reward);
        var claimant = player.getUUID();
        doReturn(false).when(team); teamType.getMethod("isRewardClaimed",UUID.class,rewardType).invoke(team,claimant,reward);
        var marked=new java.util.concurrent.atomic.AtomicBoolean();
        var uuid=player.getUUID();
        doAnswer(c->{marked.set(true);return true;}).when(team);
        teamType.getMethod("markRewardAsClaimed",UUID.class,rewardType,long.class).invoke(team,uuid,reward,1L);
        doThrow(new IllegalStateException("simulated command dispatch failure")).when(reward);
        commandType.getMethod("claim",ServerPlayer.class,boolean.class).invoke(reward,player,false);
        try {teamType.getMethod("claimReward",ServerPlayer.class,rewardType,boolean.class,long.class).invoke(team,player,reward,false,1L);}
        catch(InvocationTargetException expected){assertInstanceOf(IllegalStateException.class,expected.getCause());}
        assertFalse(marked.get(),"FTB recorded the reward as claimed before its command failed");
    }

    @ParameterizedTest @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void commandClaimsWaitForTheirQueueAndCannotBeClaimedTwice(boolean queued, boolean denied) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(net.neoforged.fml.ModList.get().isLoaded("ftbquests"));
        var teamType = Class.forName("dev.ftb.mods.ftbquests.quest.TeamData");
        var rewardType = Class.forName("dev.ftb.mods.ftbquests.quest.reward.Reward");
        var commandType = Class.forName("dev.ftb.mods.ftbquests.quest.reward.CommandReward");
        var team = mock(teamType, CALLS_REAL_METHODS);
        var reward = commandRewardMock(commandType);
        var id = player.getUUID();
        var marks = new AtomicInteger();
        var attempts = new AtomicInteger();
        var notices = new AtomicInteger();
        doReturn(false).when(team); teamType.getMethod("isRewardBlocked", rewardType).invoke(team, reward);
        doAnswer(call -> marks.get() != 0).when(team);
        teamType.getMethod("isRewardClaimed", UUID.class, rewardType).invoke(team, id, reward);
        doAnswer(call -> { marks.incrementAndGet(); return true; }).when(team);
        teamType.getMethod("markRewardAsClaimed", UUID.class, rewardType, long.class).invoke(team, id, reward, 1L);
        doAnswer(call -> {
            attempts.incrementAndGet();
            QuestCommandAuthority.dispatch(source(denied ? 0 : 2), command -> execute("sensitive", command));
            QuestRewardClaims.notifyClaim(notices::incrementAndGet);
            return true;
        }).when(reward);
        commandType.getMethod("claim", ServerPlayer.class, boolean.class).invoke(reward, player, false);
        var claim = teamType.getMethod("claimReward", ServerPlayer.class, rewardType, boolean.class, long.class);
        Runnable request = () -> {
            try { claim.invoke(team, player, reward, false, 1L); }
            catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
        };
        if (queued) {
            dispatcher.register(Commands.literal("claim").requires(s -> s.hasPermission(2)).executes(c -> {
                request.run(); request.run();
                // A denied parse finishes immediately and can be retried; an enqueued claim stays reserved.
                assertEquals(denied ? 2 : 1, attempts.get());
                assertEquals(0, marks.get()); assertEquals(0, notices.get());
                return 1;
            }));
            execute("claim", commandBlock(2));
        } else { request.run(); request.run(); }
        assertEquals(denied ? 0 : 1, marks.get());
        assertEquals(denied ? 0 : 1, notices.get());
        assertEquals(denied ? 0 : 1, ran.get());
        request.run();
        assertEquals(denied ? 3 : 1, attempts.get());
    }

    @Test void partiallyExecutedCommandRewardIsCommittedWithoutAutomaticRedelivery() {
        var marks = new AtomicInteger();
        var failures = new AtomicInteger();
        var releases = new AtomicInteger();
        QuestRewardClaims.claim(() -> QuestCommandAuthority.dispatch(source(2), reward -> {
            execute("sensitive", reward);
            execute("missing_command", reward);
        }), marks::incrementAndGet, failures::incrementAndGet, releases::incrementAndGet);
        assertEquals(1, ran.get()); assertEquals(1, marks.get());
        assertEquals(0, failures.get()); assertEquals(1, releases.get());
    }

    @ParameterizedTest @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void nativeFtbClaimRecordsAndRepeatableCountersChangeOnlyAfterExecution(boolean denied, boolean locksTeam) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(net.neoforged.fml.ModList.get().isLoaded("ftbquests"));
        var teamType = Class.forName("dev.ftb.mods.ftbquests.quest.TeamData");
        var fileType = Class.forName("dev.ftb.mods.ftbquests.quest.BaseQuestFile");
        var questType = Class.forName("dev.ftb.mods.ftbquests.quest.Quest");
        var rewardType = Class.forName("dev.ftb.mods.ftbquests.quest.reward.Reward");
        var commandType = Class.forName("dev.ftb.mods.ftbquests.quest.reward.CommandReward");
        var team = teamType.getConstructor(UUID.class, fileType).newInstance(UUID.randomUUID(), mock(fileType));
        var quest = mock(questType);
        var reward = commandRewardMock(commandType);
        var id = player.getUUID();
        doReturn(quest).when(reward); rewardType.getMethod("getQuest").invoke(reward);
        doReturn(42L).when(quest); questType.getMethod("getId").invoke(quest);
        doReturn(true).when(quest); questType.getMethod("canBeRepeated").invoke(quest);
        doReturn(true).when(quest); questType.getMethod("resetProgressIfRepeatable", teamType, UUID.class).invoke(quest, team, id);
        doAnswer(call -> {
            QuestCommandAuthority.dispatch(source(denied ? 0 : 2), command -> execute("sensitive", command));
            if (locksTeam) {
                teamType.getMethod("setLocked", boolean.class).invoke(team, true);
                teamType.getMethod("setRewardsBlocked", boolean.class).invoke(team, true);
            }
            return true;
        }).when(reward);
        commandType.getMethod("claim", ServerPlayer.class, boolean.class).invoke(reward, player, false);
        var claim = teamType.getMethod("claimReward", ServerPlayer.class, rewardType, boolean.class, long.class);
        claim.invoke(team, player, reward, false, 1000L);
        assertEquals(!denied, teamType.getMethod("isRewardClaimed", UUID.class, rewardType).invoke(team, id, reward));
        assertEquals(denied ? 0 : 1, teamType.getMethod("getCompletionCount", questType).invoke(team, quest));
        var verified = verify(quest, times(denied ? 0 : 1));
        questType.getMethod("resetProgressIfRepeatable", teamType, UUID.class).invoke(verified, team, id);
        if (!denied) {
            claim.invoke(team, player, reward, false, 1000L);
            assertEquals(1, ran.get());
        } else {
            teamType.getMethod("setLocked", boolean.class).invoke(team, true);
            claim.invoke(team, player, reward, false, 1000L);
            var verifiedReward = verify(reward, times(1));
            commandType.getMethod("claim", ServerPlayer.class, boolean.class).invoke(verifiedReward, player, false);
        }
    }

    @Test void opaqueCustomExecutorsCannotMutateThenLeaveARewardRetryable() {
        var marks = new AtomicInteger();
        dispatcher.register(Commands.literal("opaque").executes(new net.minecraft.commands.execution.CustomCommandExecutor.CommandAdapter<CommandSourceStack>() {
            @Override public void run(CommandSourceStack source, ContextChain<CommandSourceStack> chain,
                    net.minecraft.commands.execution.ChainModifiers modifiers,
                    net.minecraft.commands.execution.ExecutionControl<CommandSourceStack> control) {
                ran.incrementAndGet();
                source.sendFailure(Component.literal("error after changing the world"));
            }
        }));
        var notices = new AtomicInteger();
        var partialErrors = new AtomicInteger();
        QuestRewardClaims.claim(() -> {
            QuestCommandAuthority.dispatch(source(2), reward -> execute("opaque", reward));
            QuestRewardClaims.notifyClaim(notices::incrementAndGet);
        }, marks::incrementAndGet, () -> fail("Side effects must retain the claim"), partialErrors::incrementAndGet, () -> {});
        assertEquals(1, ran.get()); assertEquals(1, marks.get());
        assertEquals(1, partialErrors.get()); assertEquals(0, notices.get());
    }

    @Test void commandBlockSourcesSelectedAsPlayersKeepNativeLevelWithoutBeingElevated() {
        dispatcher.register(Commands.literal("admin").requires(s -> s.hasPermission(4)).executes(c -> ran.incrementAndGet()));
        execute("admin", commandBlock(2).withEntity(player));
        assertEquals(0, ran.get());
        execute("sensitive", commandBlock(2).withEntity(player));
        assertEquals(1, ran.get());
        grants.add(CommandGate.node("execute"));
        CommandGate.runQueue(source(4), () -> execute("sensitive", commandBlock(2).withEntity(player)));
        assertEquals(1, ran.get(), "Selected player laundered an originating player's denied command");
        execute("sensitive", source(4)); assertEquals(1, ran.get());
    }


    @Test void reviewCommandBlockFunctionKeepsAutomationAuthorityWhenExecutingAsPlayer() {
        var console=new CommandSourceStack(server,Vec3.ZERO,Vec2.ZERO,level,2,"Server",Component.literal("Server"),server,null);
        var id=net.minecraft.resources.ResourceLocation.parse("review:as_player");
        var function=net.minecraft.commands.functions.CommandFunction.fromLines(id,dispatcher,console,java.util.List.of("sensitive"));
        var library=mock(net.minecraft.server.ServerFunctionLibrary.class);
        when(library.getTag(any())).thenReturn(java.util.List.of());
        var manager=new net.minecraft.server.ServerFunctionManager(server,library);
        when(player.getName()).thenReturn(Component.literal("QuestTester"));
        when(player.getDisplayName()).thenReturn(Component.literal("QuestTester"));
        dispatcher.register(Commands.literal("review_queue_as_player").requires(c->c.hasPermission(2)).executes(c->{
            manager.execute(function,c.getSource().withEntity(player));return 1;
        }));
        execute("review_queue_as_player",commandBlock(2));
        assertEquals(1,ran.get(),"Command-block function became gated by the selected player's missing grants");
    }


    @Test void reviewNativeExecuteAsPlayerFunctionFromBlockRetainsAutomationAuthority() {
        net.minecraft.server.commands.ExecuteCommand.register(dispatcher,mock(net.minecraft.commands.CommandBuildContext.class,RETURNS_DEEP_STUBS));
        net.minecraft.server.commands.FunctionCommand.register(dispatcher);
        var console=new CommandSourceStack(server,Vec3.ZERO,Vec2.ZERO,level,2,"Server",Component.literal("Server"),server,null);
        var id=net.minecraft.resources.ResourceLocation.parse("review:as_player");
        var function=net.minecraft.commands.functions.CommandFunction.fromLines(id,dispatcher,console,java.util.List.of("sensitive"));
        var library=mock(net.minecraft.server.ServerFunctionLibrary.class);
        when(library.getTag(any())).thenReturn(java.util.List.of());
        when(library.getFunction(id)).thenReturn(java.util.Optional.of(function));
        var manager=new net.minecraft.server.ServerFunctionManager(server,library);
        when(server.getFunctions()).thenReturn(manager);
        var players=mock(net.minecraft.server.players.PlayerList.class);
        when(server.getPlayerList()).thenReturn(players);
        when(players.getPlayerByName("QuestTester")).thenReturn(player);
        when(player.getName()).thenReturn(Component.literal("QuestTester"));
        when(player.getDisplayName()).thenReturn(Component.literal("QuestTester"));
        execute("execute as QuestTester run function review:as_player",commandBlock(2));
        assertEquals(1,ran.get(),"Vanilla execute/function lost command-block authority");
    }


}
