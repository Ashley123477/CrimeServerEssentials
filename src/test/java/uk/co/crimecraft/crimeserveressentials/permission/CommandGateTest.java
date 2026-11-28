package uk.co.crimecraft.crimeserveressentials.permission;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.context.ContextChain;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import net.minecraft.commands.execution.ExecutionContext;
import net.minecraft.commands.execution.Frame;
import net.minecraft.commands.execution.tasks.BuildContexts;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.profiling.InactiveProfiler;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommandGateTest {
    private final Set<String> grants = new HashSet<>();
    private CommandDispatcher<CommandSourceStack> dispatcher;
    private CommandSourceStack source, console, elevated;
    private ServerPlayer player;
    private MinecraftServer server;
    private Commands commands;
    private CommandGate gate;
    private IEventBus bus;
    private PermissionService permissionService;

    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }

    @BeforeEach void setup() {
        dispatcher = new CommandDispatcher<>();
        server = mock(MinecraftServer.class);
        commands = mock(Commands.class);
        when(server.getCommands()).thenReturn(commands);
        when(commands.getDispatcher()).thenReturn(dispatcher);
        when(server.getProfiler()).thenReturn(InactiveProfiler.INSTANCE);
        player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(UUID.randomUUID());
        source = mock(CommandSourceStack.class);
        when(source.getEntity()).thenReturn(player);
        when(source.getServer()).thenReturn(server);
        elevated = mock(CommandSourceStack.class);
        when(elevated.getEntity()).thenReturn(player);
        when(elevated.getServer()).thenReturn(server);
        when(elevated.hasPermission(anyInt())).thenReturn(true);
        when(elevated.withPermission(4)).thenReturn(elevated);
        when(elevated.callback()).thenReturn(net.minecraft.commands.CommandResultCallback.EMPTY);
        when(source.withPermission(4)).thenReturn(elevated);
        console = mock(CommandSourceStack.class);
        when(console.getServer()).thenReturn(server);
        when(console.hasPermission(anyInt())).thenReturn(true);
        when(console.callback()).thenReturn(net.minecraft.commands.CommandResultCallback.EMPTY);
        var permissions = mock(PermissionService.class);
        when(permissions.has(eq(player), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        when(permissions.has(eq(player.getUUID()), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        when(permissions.hasCommand(eq(player.getUUID()), anyString(), anyString())).thenAnswer(call -> {
            String root = call.getArgument(1), path = call.getArgument(2);
            while (true) {
                if (grants.contains(CommandGate.node(path))) return true;
                if (path.equals(root)) return false;
                path = path.substring(0, path.lastIndexOf('.'));
            }
        });
        when(permissions.decision(eq(player.getUUID()), anyString())).thenAnswer(call -> java.util.Optional.of(grants.contains(call.getArgument(1))));
        gate = new CommandGate(permissions);
        bus = BusBuilder.builder().build();
        CommandGate.register(permissions, bus);
        var players = mock(PlayerList.class);
        when(server.getPlayerList()).thenReturn(players);
        when(players.getPlayers()).thenReturn(java.util.List.of(player));
        dispatcher.register(Commands.literal("public").executes(c -> 1));
    }

    @AfterEach void cleanup() { bus.post(new ServerStoppedEvent(server)); }

    private String missing(String input, CommandSourceStack parsingSource) {
        return gate.missing(source, input, dispatcher.parse(input, parsingSource).getContext().build(input));
    }

    private boolean visible(String name) {
        var output = new RootCommandNode<SharedSuggestionProvider>();
        var mapping = new java.util.HashMap<CommandNode<CommandSourceStack>, CommandNode<SharedSuggestionProvider>>();
        net.neoforged.neoforge.server.command.CommandHelper.mergeCommandNode(dispatcher.getRoot(), output, mapping,
                source, c -> 0, provider -> null);
        return output.getChild(name) != null;
    }

    @Test void allPlayerCommandsDenyByDefaultEvenForOperators() {
        assertFalse(visible("public"));
        when(source.hasPermission(anyInt())).thenReturn(true);
        assertFalse(visible("public"));
        assertEquals("crimeserveressentials.command.public", missing("public", console));
        grants.add(CommandGate.node("public"));
        assertTrue(visible("public"));
        assertNull(missing("public", source));
    }

    @Test void mergingClientCommandsDoesNotGrantOrRetainAnyServerCommandAuthority() throws Exception {
        var ran=new java.util.concurrent.atomic.AtomicInteger();
        dispatcher.register(Commands.literal("sensitive").requires(s->s.hasPermission(4)).executes(c->ran.incrementAndGet()));
        when(source.hasPermission(4)).thenReturn(true);
        when(server.getGameRules()).thenReturn(new net.minecraft.world.level.GameRules());
        var client=ClientCommandTreeTest.clientSource(); var local=new CommandDispatcher<CommandSourceStack>();
        local.register(Commands.literal("sensitive").executes(c->1));
        assertNotNull(ClientCommandTreeTest.merge(local,client).getChild("sensitive"));
        assertFalse(visible("sensitive")); executeAuthorized("sensitive"); assertEquals(0,ran.get());
        grants.add(CommandGate.node("sensitive"));
        assertTrue(visible("sensitive")); executeAuthorized("sensitive"); assertEquals(1,ran.get());
        ClientCommandTreeTest.merge(local,client); grants.clear();
        assertFalse(visible("sensitive")); executeAuthorized("sensitive"); assertEquals(1,ran.get());
        assertFalse(CommandGate.authorizesPermission(player,"example.command"));
    }

    @Test void serverPermissionsRemainLiveInsideTreeEvaluationAfterAClientMerge() {
        var client=ClientCommandTreeTest.clientSource();
        ClientCommandTreeTest.merge(new CommandDispatcher<>(),client);
        var root=dispatcher.register(Commands.literal("native").requires(s->s.hasPermission(4)).executes(c->1));
        CommandGate.queryTreeEvaluation(source,()->{
            assertFalse(CommandGate.canUse(root,source));
            grants.add(CommandGate.node("native")); assertTrue(CommandGate.canUse(root,source));
            grants.clear(); assertFalse(CommandGate.canUse(root,source));
            return null;
        });
        assertEquals(CommandGate.node("native"),missing("native",console));
    }

    @Test void rootGrantSuppliesNativeLevelWhileRetainingOtherRequirements() {
        dispatcher.register(Commands.literal("native").requires(s -> s.hasPermission(2)).executes(c -> 1));
        grants.add(CommandGate.node("native"));
        assertTrue(visible("native"));
        dispatcher.register(Commands.literal("feature").requires(s -> grants.contains("feature.grant")).executes(c -> 1));
        grants.add("feature.grant");
        assertFalse(visible("feature"));
        grants.add(CommandGate.node("feature"));
        assertTrue(visible("feature"));
        grants.remove("feature.grant");
        assertFalse(visible("feature"));
    }

    @Test void nativeCommandRunsWithRootGrantAloneAndRetainsPlayerIdentity() throws Exception {
        var ran = new java.util.concurrent.atomic.AtomicInteger();
        dispatcher.register(Commands.literal("native").requires(s -> s.hasPermission(4)).executes(c -> {
            assertSame(player, c.getSource().getEntity());
            assertTrue(c.getSource().hasPermission(4));
            return ran.incrementAndGet();
        }));
        when(server.getGameRules()).thenReturn(new net.minecraft.world.level.GameRules());
        executeAuthorized("native");
        assertEquals(0, ran.get());
        grants.add(CommandGate.node("native"));
        executeAuthorized("native");
        assertEquals(1, ran.get());
        assertFalse(source.hasPermission(4));
        grants.clear();
        executeAuthorized("native");
        assertEquals(1, ran.get());
    }

    @Test void grantedPlayersCannotWriteCommandBlockTextUnlessVanillaWouldLetThem() throws Exception {
        var level = mock(net.minecraft.server.level.ServerLevel.class);
        when(level.getServer()).thenReturn(server);
        when(server.getPlayerList().getPlayer(player.getUUID())).thenReturn(player);
        var block = new net.minecraft.world.level.BaseCommandBlock() {
            @Override public net.minecraft.server.level.ServerLevel getLevel() { return level; }
            @Override public void onUpdated() {}
            @Override public net.minecraft.world.phys.Vec3 getPosition() { return net.minecraft.world.phys.Vec3.ZERO; }
            @Override public CommandSourceStack createCommandSourceStack() { return console; }
            @Override public boolean isValid() { return true; }
        };
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("Command", "gamemode creative Someone");
        dispatcher.register(Commands.literal("writeblock").requires(s -> s.hasPermission(2)).executes(c -> { block.load(tag, null); return 1; }));
        when(server.getGameRules()).thenReturn(new net.minecraft.world.level.GameRules());
        grants.add(CommandGate.node("writeblock"));

        executeAuthorized("writeblock");
        assertEquals("", block.getCommand());

        when(player.canUseGameMasterBlocks()).thenReturn(true);
        executeAuthorized("writeblock");
        assertEquals("gamemode creative Someone", block.getCommand());

        // Outside any player command (world loading, console) the stored text is kept.
        when(player.canUseGameMasterBlocks()).thenReturn(false);
        block.setCommand("");
        block.load(tag, null);
        assertEquals("gamemode creative Someone", block.getCommand());
    }

    private void executeAuthorized(String input) throws Exception {
        // Exercise the transformed authorization handler and real queue without firing the unstarted LP test listener.
        var authorize = java.util.Arrays.stream(Commands.class.getDeclaredMethods())
                .filter(method -> method.getName().contains("cse$authorizeCommand")).findFirst().orElseThrow();
        authorize.setAccessible(true);
        @SuppressWarnings("unchecked") var parsed = (ParseResults<CommandSourceStack>) authorize.invoke(commands, dispatcher.parse(input, source));
        var finish = Commands.class.getDeclaredMethod("finishParsing", ParseResults.class, String.class, CommandSourceStack.class);
        finish.setAccessible(true);
        @SuppressWarnings("unchecked") var chain = (ContextChain<CommandSourceStack>) finish.invoke(null, parsed, input, parsed.getContext().getSource());
        if (chain != null) Commands.executeCommandInContext(parsed.getContext().getSource(), execution ->
                ExecutionContext.queueInitialCommandExecution(execution, input, chain, parsed.getContext().getSource(), net.minecraft.commands.CommandResultCallback.EMPTY));
    }

    @Test void standardNeoForgePermissionChecksUseCommandAuthorityOnlyForTheActor() {
        var permission = new net.neoforged.neoforge.server.permission.nodes.PermissionNode<>("example", "command",
                net.neoforged.neoforge.server.permission.nodes.PermissionTypes.BOOLEAN, (p, id, context) -> false);
        dispatcher.register(Commands.literal("example").requires(s -> {
            assertFalse(CommandGate.authorizesPermission(player, "example.exempt"));
            var target = mock(ServerPlayer.class); when(target.getUUID()).thenReturn(UUID.randomUUID());
            assertFalse(CommandGate.authorizesPermission(target, permission.getNodeName()));
            return net.neoforged.neoforge.server.permission.PermissionAPI.getPermission(player, permission);
        }).executes(c -> 1));
        grants.add(CommandGate.node("example"));
        assertTrue(visible("example"));
        assertFalse(CommandGate.authorizesPermission(player, permission.getNodeName()));
    }

    @Test void namespacesAliasesAndSlashNamedWorldEditCommandsNeedTheirOwnGrants() {
        for (String name : java.util.List.of("minecraft:public", "alias", "/wand"))
            dispatcher.register(Commands.literal(name).executes(c -> 1));
        grants.add(CommandGate.node("public"));
        for (String name : java.util.List.of("minecraft:public", "alias", "/wand")) {
            assertFalse(visible(name));
            assertEquals(CommandGate.node(name), missing(name, console));
            grants.add(CommandGate.node(name));
            assertTrue(visible(name));
            assertNull(missing(name, source));
        }
    }

    @Test void aliasesCannotBypassThePermissionOfTheirRedirectTarget() {
        var target = dispatcher.register(Commands.literal("admin").then(Commands.literal("run").executes(c -> 1)));
        dispatcher.register(Commands.literal("alias").redirect(target));
        grants.add(CommandGate.node("alias"));
        assertEquals(CommandGate.node("admin"), missing("alias run", console));
        grants.add(CommandGate.node("admin"));
        assertNull(missing("alias run", source));
    }

    @Test void executeChainsCheckNestedCommandsUsingTheInitiatingPlayer() {
        dispatcher.register(Commands.literal("execute").then(Commands.literal("run").redirect(dispatcher.getRoot(), c -> console)));
        grants.add(CommandGate.node("execute"));
        assertEquals(CommandGate.node("public"), missing("execute run public", console));
        grants.add(CommandGate.node("public"));
        assertNull(missing("execute run public", source));
        grants.remove(CommandGate.node("execute"));
        assertEquals(CommandGate.node("execute"), missing("execute run public", console));
    }

    @Test void minecraftExecutionRechecksRevocationsAfterParsing() throws Exception {
        grants.add(CommandGate.node("public"));
        var parsed = dispatcher.parse("public", source);
        grants.clear();
        var finishParsing = Commands.class.getDeclaredMethod("finishParsing", ParseResults.class, String.class, CommandSourceStack.class);
        finishParsing.setAccessible(true);
        assertNull(finishParsing.invoke(null, parsed, "public", source));
        verify(source).sendFailure(argThat(message -> message.getString().contains(CommandGate.node("public"))));
    }

    @Test void cachedFunctionCommandsAreCheckedAtQueueExecution() {
        var parsed = dispatcher.parse("public", console);
        var chain = ContextChain.tryFlatten(parsed.getContext().build("public")).orElseThrow();
        @SuppressWarnings("unchecked") var execution = (ExecutionContext<CommandSourceStack>) mock(ExecutionContext.class);
        var frame = mock(Frame.class);
        new BuildContexts.Unbound<>("public", chain).execute(source, execution, frame);
        verify(execution, never()).queueNext(any());
        verify(source).sendFailure(any());
        grants.add(CommandGate.node("public"));
        new BuildContexts.Unbound<>("public", chain).execute(source, execution, frame);
        verify(execution).queueNext(any());
    }

    @Test void sourceReplacementCannotLaunderPlayerPermissionsThroughFunctions() {
        var ran = new java.util.concurrent.atomic.AtomicInteger();
        dispatcher.register(Commands.literal("sensitive").executes(c -> ran.incrementAndGet()));
        var parsed = dispatcher.parse("sensitive", console);
        var chain = ContextChain.tryFlatten(parsed.getContext().build("sensitive")).orElseThrow();
        when(server.getGameRules()).thenReturn(new net.minecraft.world.level.GameRules());
        Commands.executeCommandInContext(source, execution -> ExecutionContext.queueInitialCommandExecution(
                execution, "sensitive", chain, console, net.minecraft.commands.CommandResultCallback.EMPTY));
        assertEquals(0, ran.get());
        grants.add(CommandGate.node("sensitive"));
        Commands.executeCommandInContext(source, execution -> ExecutionContext.queueInitialCommandExecution(
                execution, "sensitive", chain, console, net.minecraft.commands.CommandResultCallback.EMPTY));
        assertEquals(1, ran.get());
    }

    @Test void initiatorScopeIsClearedEvenWhenExecutionFails() {
        assertThrows(IllegalStateException.class, () -> CommandGate.runQueue(source, () -> { throw new IllegalStateException("failed"); }));
        assertTrue(CommandGate.check(console, "public", dispatcher.parse("public", console).getContext().build("public")));
    }

    @Test void consoleAndNonPlayerAutomationKeepNativeRules() {
        assertTrue(dispatcher.getRoot().getChild("public").canUse(console));
        assertNull(gate.missing(console, "public", dispatcher.parse("public", console).getContext().build("public")));
        assertTrue(CommandGate.check(console, "public", dispatcher.parse("public", console).getContext().build("public")));
    }

    @Test void lateRegisteredRootsAreImmediatelyGated() {
        var late = dispatcher.register(Commands.literal("late").executes(c -> 1));
        assertFalse(visible("late"));
        grants.add(CommandGate.node("late"));
        assertTrue(visible("late"));
        grants.clear();
        assertFalse(visible("late"));
    }

    @Test void permissionChangesResendTheVisibleCommandTreeWithoutReconnecting() {
        var tick = new ServerTickEvent.Post(() -> true, server);
        bus.post(tick);
        verify(commands).sendCommands(player);
        bus.post(tick);
        verify(commands).sendCommands(player);
        grants.add(CommandGate.node("public"));
        bus.post(tick);
        verify(commands, times(2)).sendCommands(player);
        grants.clear();
        bus.post(tick);
        verify(commands, times(3)).sendCommands(player);
    }

    @Test void movingADeepBranchImmediatelyUsesItsNewPermissionRoot() {
        var first = dispatcher.register(Commands.literal("first").then(Commands.literal("branch")));
        var second = dispatcher.register(Commands.literal("second"));
        var branch = first.getChild("branch");
        var leaf = Commands.literal("leaf").requires(s -> s.hasPermission(2)).executes(c -> 1).build();
        branch.addChild(leaf);
        grants.add(CommandGate.node("first"));
        assertTrue(CommandGate.canUse(leaf, source));
        uk.co.crimecraft.crimeserveressentials.module.utility.CommandRoots.remove(branch, "leaf");
        second.addChild(leaf); grants.clear(); grants.add(CommandGate.node("second"));
        assertTrue(CommandGate.canUse(leaf, source));
        assertTrue(visible("second"));
        grants.clear(); grants.add(CommandGate.node("first"));
        assertFalse(CommandGate.canUse(leaf, source));
    }

    @Test void sharedBranchesGainAndLosePermissionRootsWithoutChangingRootCount() {
        var first = dispatcher.register(Commands.literal("first"));
        var second = dispatcher.register(Commands.literal("second"));
        var leaf = Commands.literal("leaf").executes(c -> 1).build(); first.addChild(leaf);
        grants.add(CommandGate.node("second"));
        assertFalse(CommandGate.canUse(leaf, source));
        second.addChild(leaf); assertTrue(CommandGate.canUse(leaf, source));
        uk.co.crimecraft.crimeserveressentials.module.utility.CommandRoots.remove(second, "leaf");
        assertFalse(CommandGate.canUse(leaf, source));
    }

    @Test void structuralChangesResendClientTreesEvenWhenAllowedRootsAreUnchanged() {
        var first = dispatcher.register(Commands.literal("first"));
        var second = dispatcher.register(Commands.literal("second"));
        var leaf = Commands.literal("leaf").executes(c -> 1).build(); first.addChild(leaf);
        grants.add(CommandGate.node("first")); grants.add(CommandGate.node("second"));
        var tick = new ServerTickEvent.Post(() -> true, server);
        bus.post(tick); bus.post(tick); verify(commands).sendCommands(player);
        uk.co.crimecraft.crimeserveressentials.module.utility.CommandRoots.remove(first, "leaf"); second.addChild(leaf);
        bus.post(tick); bus.post(tick); verify(commands, times(2)).sendCommands(player);
    }

    @Test void failedRecursiveTreeCopiesReleaseTheirStructuralEvaluationScope() {
        var first = dispatcher.register(Commands.literal("first"));
        var second = dispatcher.register(Commands.literal("second"));
        var leaf = Commands.literal("leaf").executes(c -> 1).build(); first.addChild(leaf);
        grants.add(CommandGate.node("first")); grants.add(CommandGate.node("broken"));
        dispatcher.register(Commands.literal("broken").requires(s -> { throw new IllegalStateException("broken requirement"); }));
        assertThrows(IllegalStateException.class, () -> visible("first"));
        uk.co.crimecraft.crimeserveressentials.module.utility.CommandRoots.remove(first, "leaf"); second.addChild(leaf);
        grants.clear(); grants.add(CommandGate.node("second"));
        assertTrue(CommandGate.canUse(leaf, source));
    }

    @Test void modGrantControlsRealExecutionTreeHelpPredicatesAndLiveRevocation() throws Exception {
        var data=useModPermissions();
        var ran=new java.util.concurrent.atomic.AtomicInteger();
        dispatcher.register(Commands.literal("/set").requires(s->s.hasPermission(4)).executes(c->ran.incrementAndGet()));
        when(server.getGameRules()).thenReturn(new net.minecraft.world.level.GameRules());
        assertFalse(visible("/set"));
        when(data.checkPermission(CommandGate.modNode("worldedit"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        assertTrue(visible("/set"));
        assertTrue(CommandGate.canUse(dispatcher.getRoot().getChild("/set"),source));
        assertFalse(visible("public"));
        executeAuthorized("/set");
        assertEquals(1,ran.get());
        bus.post(new ServerTickEvent.Post(()->true,server));
        when(data.checkPermission(CommandGate.modNode("worldedit"))).thenReturn(net.luckperms.api.util.Tristate.UNDEFINED);
        assertFalse(visible("/set"));
        executeAuthorized("/set");
        assertEquals(1,ran.get());
        bus.post(new ServerTickEvent.Post(()->true,server));
        verify(commands,times(2)).sendCommands(player);
    }

    @Test void modGrantsKeepNestedCommandsRedirectsAndExplicitDenialsGated() {
        var data=useModPermissions();
        var target=dispatcher.register(Commands.literal("/set").then(Commands.literal("stone").executes(c->1)));
        dispatcher.register(Commands.literal("wealias").redirect(target));
        dispatcher.register(Commands.literal("execute").then(Commands.literal("run").redirect(dispatcher.getRoot(),c->console)));
        when(data.checkPermission(CommandGate.modNode("worldedit"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        assertNull(missing("wealias stone",console));
        when(data.checkPermission(CommandGate.node("/set"))).thenReturn(net.luckperms.api.util.Tristate.FALSE);
        assertEquals(CommandGate.node("/set"),missing("wealias stone",console));
        when(data.checkPermission(CommandGate.node("execute"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        assertEquals(CommandGate.node("public"),missing("execute run public",console));
        assertEquals(CommandGate.node("/set"),missing("execute run /set stone",console));
    }

    private net.luckperms.api.cacheddata.CachedPermissionData useModPermissions() {
        var api=mock(net.luckperms.api.LuckPerms.class,RETURNS_DEEP_STUBS);
        var user=mock(net.luckperms.api.model.user.User.class,RETURNS_DEEP_STUBS);
        var data=mock(net.luckperms.api.cacheddata.CachedPermissionData.class);
        var options=mock(net.luckperms.api.query.QueryOptions.class);
        when(data.checkPermission(anyString())).thenReturn(net.luckperms.api.util.Tristate.UNDEFINED);
        when(api.getUserManager().getUser(player.getUUID())).thenReturn(user);
        when(api.getContextManager().getQueryOptions(user)).thenReturn(java.util.Optional.of(options));
        when(user.getCachedData().getPermissionData(options)).thenReturn(data);
        var permissions=new PermissionService(()->api,root->java.util.Set.of("/set","wealias").contains(root)?"worldedit":null);
        permissionService = permissions;
        bus.post(new ServerStoppedEvent(server));
        bus=BusBuilder.builder().build();
        gate=new CommandGate(permissions);
        CommandGate.register(permissions,bus);
        return data;
    }

    private java.util.concurrent.atomic.AtomicInteger registerCrime() {
        var ran = new java.util.concurrent.atomic.AtomicInteger();
        dispatcher.register(Commands.literal("crime").requires(s -> s.hasPermission(3))
                .executes(c -> { ran.addAndGet(100); return 1; })
                .then(Commands.literal("unstuck").executes(c -> { ran.incrementAndGet(); return 1; })
                        .then(Commands.literal("cancel").executes(c -> { ran.incrementAndGet(); return 1; })))
                .then(Commands.literal("reload").requires(s -> s.hasPermission(4))
                        .executes(c -> { ran.addAndGet(100); return 1; })));
        when(server.getGameRules()).thenReturn(new net.minecraft.world.level.GameRules());
        return ran;
    }

    @Test void subcommandAloneRunsAndSuggestsItsBranchWithoutGrantingRootOrSiblings() throws Exception {
        var data = useModPermissions();
        var ran = registerCrime();
        when(data.checkPermission(CommandGate.node("crime.unstuck"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        var tree = ClientCommandTreeTest.merge(dispatcher, source).getChild("crime");
        assertNotNull(tree);
        assertNull(tree.getCommand(), "Ancestor is navigable, not executable");
        assertNotNull(tree.getChild("unstuck").getCommand());
        assertNotNull(tree.getChild("unstuck").getChild("cancel"));
        assertNull(tree.getChild("reload"));
        executeAuthorized("crime unstuck");
        executeAuthorized("crime unstuck cancel");
        executeAuthorized("crime reload");
        executeAuthorized("crime");
        assertEquals(2, ran.get());
        when(source.hasPermission(anyInt())).thenReturn(true);
        executeAuthorized("crime reload");
        assertEquals(2, ran.get(), "OP/native level cannot bypass the branch gate");
        assertFalse(permissionService.has(player, CommandGate.node("crime")));
        assertFalse(CommandGate.authorizesPermission(player, "example.command"));
    }

    @Test void deeplyGrantedLeafDoesNotExecuteItsAncestorsAndRevokesCachedParses() throws Exception {
        var data = useModPermissions();
        var ran = registerCrime();
        when(data.checkPermission(CommandGate.node("crime.unstuck.cancel"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        var tree = ClientCommandTreeTest.merge(dispatcher, source).getChild("crime");
        assertNull(tree.getCommand());
        assertNull(tree.getChild("unstuck").getCommand());
        assertNotNull(tree.getChild("unstuck").getChild("cancel").getCommand());
        executeAuthorized("crime unstuck");
        executeAuthorized("crime unstuck cancel");
        assertEquals(1, ran.get());
        var parsed = CommandGate.authorize(dispatcher.parse("crime unstuck cancel", source));
        when(data.checkPermission(CommandGate.node("crime.unstuck.cancel"))).thenReturn(net.luckperms.api.util.Tristate.UNDEFINED);
        assertFalse(CommandGate.check(elevated, "crime unstuck cancel", parsed.getContext().build("crime unstuck cancel")));
        assertFalse(visible("crime"));
        var chain = ContextChain.tryFlatten(parsed.getContext().build("crime unstuck cancel")).orElseThrow();
        @SuppressWarnings("unchecked") var execution = (ExecutionContext<CommandSourceStack>) mock(ExecutionContext.class);
        new BuildContexts.Unbound<>("crime unstuck cancel", chain).execute(source, execution, mock(Frame.class));
        verify(execution, never()).queueNext(any());
    }

    @Test void childDenialOverridesRootAndModBundleAndRefreshesAnAlreadyVisibleRoot() throws Exception {
        var data = useModPermissions();
        var ran = registerCrime();
        when(data.checkPermission(CommandGate.node("crime"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        var tick = new ServerTickEvent.Post(() -> true, server);
        bus.post(tick);
        when(data.checkPermission(CommandGate.node("crime.reload"))).thenReturn(net.luckperms.api.util.Tristate.FALSE);
        bus.post(tick);
        verify(commands, times(2)).sendCommands(player);
        assertNull(ClientCommandTreeTest.merge(dispatcher, source).getChild("crime").getChild("reload"));
        executeAuthorized("crime reload");
        executeAuthorized("crime unstuck");
        assertEquals(1, ran.get());
        dispatcher.register(Commands.literal("/set").then(Commands.literal("admin").executes(c -> 1)));
        when(data.checkPermission(CommandGate.modNode("worldedit"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        when(data.checkPermission(CommandGate.node("/set.admin"))).thenReturn(net.luckperms.api.util.Tristate.FALSE);
        assertEquals(CommandGate.node("/set.admin"), missing("/set admin", console));
    }

    @Test void argumentValuesDoNotBecomePermissionPathsAndLaterLiteralsRemainIndependent() throws Exception {
        var data = useModPermissions();
        var ran = new java.util.concurrent.atomic.AtomicInteger();
        dispatcher.register(Commands.literal("inspect").then(Commands.argument("target", com.mojang.brigadier.arguments.StringArgumentType.word())
                .then(Commands.literal("view").executes(c -> ran.incrementAndGet()))
                .then(Commands.literal("edit").executes(c -> { ran.addAndGet(100); return 1; }))));
        when(server.getGameRules()).thenReturn(new net.minecraft.world.level.GameRules());
        when(data.checkPermission(CommandGate.node("inspect.view"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        executeAuthorized("inspect Alice view");
        executeAuthorized("inspect Bob view");
        executeAuthorized("inspect view edit");
        assertEquals(2, ran.get());
        var paths = PermissionSuggestions.commandPaths(dispatcher.getRoot());
        assertTrue(paths.contains("inspect.view"));
        assertFalse(paths.contains("inspect.target"));
        assertFalse(paths.contains("inspect.Alice.view"));
        when(data.checkPermission(CommandGate.node("inspect.view"))).thenReturn(net.luckperms.api.util.Tristate.UNDEFINED);
        when(data.checkPermission(CommandGate.node("inspect.Alice.view"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        executeAuthorized("inspect Alice view");
        assertEquals(2, ran.get());
    }

    @Test void subcommandRedirectsAndNestedExecuteCheckEachFullPathIncludingTheInitiator() {
        var data = useModPermissions();
        registerCrime();
        dispatcher.register(Commands.literal("alias").redirect(dispatcher.getRoot().getChild("crime")));
        dispatcher.register(Commands.literal("execute").then(Commands.literal("run").redirect(dispatcher.getRoot(), c -> console)));
        when(data.checkPermission(CommandGate.node("alias.unstuck"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        assertNotNull(missing("alias unstuck", console));
        when(data.checkPermission(CommandGate.node("crime.unstuck"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        assertNull(missing("alias unstuck", console));
        assertNotNull(missing("alias reload", console));
        when(data.checkPermission(CommandGate.node("execute.run"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        assertNull(missing("execute run crime unstuck", console));
        assertNotNull(missing("execute run crime reload", console));
        CommandGate.asInitiator(player.getUUID(), () -> {
            String allowed = "execute run crime unstuck", denied = "execute run crime reload";
            assertNull(gate.missing(console, allowed, dispatcher.parse(allowed, console).getContext().build(allowed)));
            assertNotNull(gate.missing(console, denied, dispatcher.parse(denied, console).getContext().build(denied)));
        });
    }

    @Test void scopedCseAndNeoForgeChecksAcceptSubcommandAuthorityButKeepProtectedFeaturesSeparate() throws Exception {
        var data = useModPermissions();
        var ran = new java.util.concurrent.atomic.AtomicInteger();
        var nativeNode = new net.neoforged.neoforge.server.permission.nodes.PermissionNode<>("example", "command",
                net.neoforged.neoforge.server.permission.nodes.PermissionTypes.BOOLEAN, (p, id, context) -> false);
        dispatcher.register(Commands.literal("csessentials").then(Commands.literal("reload")
                .requires(s -> permissionService.has(s, Permissions.RELOAD)
                        && net.neoforged.neoforge.server.permission.PermissionAPI.getPermission(player, nativeNode))
                .executes(c -> {
                    assertTrue(permissionService.has(c.getSource(), Permissions.RELOAD));
                    assertFalse(permissionService.has(c.getSource(), Permissions.PREFIX + "doctor.alerts"));
                    return ran.incrementAndGet();
                })));
        when(server.getGameRules()).thenReturn(new net.minecraft.world.level.GameRules());
        when(data.checkPermission(CommandGate.node("csessentials.reload"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        assertTrue(visible("csessentials"));
        executeAuthorized("csessentials reload");
        assertEquals(1, ran.get());
        assertFalse(permissionService.has(player, Permissions.RELOAD), "Scoped authority must not become a passive grant");
        assertFalse(CommandGate.authorizesPermission(player, nativeNode.getNodeName()));
    }

    @Test void sharedCrimeHelpIncludesOnlyGrantedForeignBranches() throws Exception {
        var data = useModPermissions();
        registerCrime();
        var help = new uk.co.crimecraft.crimeserveressentials.presentation.CrimeHelp(permissionService, module -> true);
        help.register(dispatcher);
        when(data.checkPermission(CommandGate.node("crime.unstuck"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        var syntax = helpSyntax(help);
        assertTrue(syntax.contains("/crime unstuck"));
        assertTrue(syntax.contains("/crime unstuck cancel"));
        assertFalse(syntax.contains("/crime reload"));
        assertFalse(syntax.contains("/crime help [category] [page]"));
        when(data.checkPermission(CommandGate.node("crime.unstuck"))).thenReturn(net.luckperms.api.util.Tristate.UNDEFINED);
        assertTrue(helpSyntax(help).stream().noneMatch(entry -> entry.startsWith("/crime")));
    }

    private java.util.List<String> helpSyntax(uk.co.crimecraft.crimeserveressentials.presentation.CrimeHelp help) throws Exception {
        var method = help.getClass().getDeclaredMethod("topics", CommandDispatcher.class, CommandSourceStack.class);
        method.setAccessible(true);
        @SuppressWarnings("unchecked") var topics = (java.util.Map<?, java.util.List<uk.co.crimecraft.crimeserveressentials.presentation.CrimeHelp.Entry>>)
                method.invoke(help, dispatcher, source);
        return topics.values().stream().flatMap(java.util.Collection::stream)
                .map(uk.co.crimecraft.crimeserveressentials.presentation.CrimeHelp.Entry::syntax).toList();
    }

    @Test void modAdapterAuthorityIsNamespacedProtectedAndRevocable() {
        var data=useModPermissions();
        assertFalse(CommandGate.authorizesModPermission(player,"worldedit","worldedit.wand"));
        when(data.checkPermission(CommandGate.modNode("worldedit"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
        assertTrue(CommandGate.authorizesModPermission(player,"worldedit","worldedit.wand"));
        assertFalse(CommandGate.authorizesModPermission(player,"worldedit","luckperms.editor"));
        assertFalse(CommandGate.authorizesModPermission(player,"worldedit","worldedit.protection.bypass"));
        when(data.checkPermission(CommandGate.modNode("worldedit"))).thenReturn(net.luckperms.api.util.Tristate.UNDEFINED);
        assertFalse(CommandGate.authorizesModPermission(player,"worldedit","worldedit.wand"));
    }

    @Test @SuppressWarnings({"rawtypes","unchecked"})
    void realWorldEditActorUsesBundleAndScopedRootAuthorityWithoutPermanentNativeGrants() throws Exception {
        Class<?> actorType;
        try { actorType=Class.forName("com.sk89q.worldedit.neoforge.NeoForgePlayer"); }
        catch(ClassNotFoundException absent) { org.junit.jupiter.api.Assumptions.abort("Optional WorldEdit integration JAR absent");return; }
        var data=useModPermissions();
        var constructor=actorType.getDeclaredConstructor(ServerPlayer.class);
        constructor.setAccessible(true);
        var cacheType=Class.forName("com.sk89q.worldedit.neoforge.ThreadSafeCache");
        var cache=cacheType.getMethod("getInstance").invoke(null);
        var online=cacheType.getDeclaredField("onlineIds");online.setAccessible(true);
        Object previousOnline=online.get(cache),actor;
        online.set(cache,new java.util.HashSet<UUID>());
        try { actor=constructor.newInstance(player); }
        finally { online.set(cache,previousOnline); }
        var check=actorType.getMethod("hasPermission",String.class);
        var pluginType=Class.forName("com.sk89q.worldedit.neoforge.NeoForgeWorldEdit");
        var instance=pluginType.getField("inst");
        Object previous=instance.get(null);
        instance.set(null,mock((Class)pluginType,RETURNS_DEEP_STUBS));
        try {
            assertEquals(false,check.invoke(actor,"worldedit.wand"));
            when(data.checkPermission(CommandGate.modNode("worldedit"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
            assertEquals(true,check.invoke(actor,"worldedit.wand"));
            assertEquals(true,check.invoke(actor,"worldedit.region.set"));
            assertEquals(net.luckperms.api.util.Tristate.UNDEFINED,data.checkPermission("worldedit.*"));
            when(data.checkPermission(CommandGate.modNode("worldedit"))).thenReturn(net.luckperms.api.util.Tristate.UNDEFINED);
            assertEquals(false,check.invoke(actor,"worldedit.wand"));
            dispatcher.register(Commands.literal("/set").requires(s->{
                try { return (boolean)check.invoke(actor,"worldedit.region.set"); }
                catch(ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
            }).executes(c->1));
            when(data.checkPermission(CommandGate.node("/set"))).thenReturn(net.luckperms.api.util.Tristate.TRUE);
            assertTrue(visible("/set"));
            assertEquals(false,check.invoke(actor,"worldedit.region.set"));
        } finally { instance.set(null,previous); }
    }
}
