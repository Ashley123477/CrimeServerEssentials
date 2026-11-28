package uk.co.crimecraft.crimeserveressentials.permission;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NativeCommandAdaptersTest {
    private CommandDispatcher<CommandSourceStack> dispatcher;
    private final Set<String> grants = new HashSet<>(), denials = new HashSet<>();
    private IEventBus bus;
    private MinecraftServer server;
    private ServerPlayer player;
    private Commands commands;
    private CommandSourceStack source, elevated;
    private URLClassLoader loader;

    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void setup() {
        dispatcher = new CommandDispatcher<>();
        server = mock(MinecraftServer.class);
        player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(UUID.randomUUID());
        commands = mock(Commands.class);
        when(server.getCommands()).thenReturn(commands);
        when(commands.getDispatcher()).thenReturn(dispatcher);
        source = mock(CommandSourceStack.class);
        elevated = mock(CommandSourceStack.class);
        for (var stack : List.of(source, elevated)) {
            when(stack.getServer()).thenReturn(server);
            when(stack.getEntity()).thenReturn(player);
            when(stack.withPermission(4)).thenReturn(elevated);
        }
        when(elevated.hasPermission(anyInt())).thenReturn(true);
        var permissions = mock(PermissionService.class);
        when(permissions.has(eq(player.getUUID()), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)) && !denials.contains(call.getArgument(1)));
        when(permissions.hasCommand(eq(player.getUUID()), anyString(), anyString())).thenAnswer(call -> {
            String root = call.getArgument(1), path = call.getArgument(2);
            while (true) {
                if (denials.contains(CommandGate.node(path))) return false;
                if (grants.contains(CommandGate.node(path))) return true;
                if (path.equals(root)) return false;
                path = path.substring(0, path.lastIndexOf('.'));
            }
        });
        bus = BusBuilder.builder().build();
        CommandGate.register(permissions, bus);
        NativeCommandAdapters.register(bus);
    }
    @AfterEach void cleanup() throws Exception {
        bus.post(new ServerStoppedEvent(server));
        if (loader != null) loader.close();
    }

    private Object luckPerms() throws Exception {
        return luckPerms(null);
    }

    private Object luckPerms(SuggestionProvider<CommandSourceStack> replacementSuggestions) throws Exception {
        var runtime = Path.of(System.getProperty("cse.adapter.lpRuntime", ".tools/luckperms-inspect/luckperms-runtime.jar")).toAbsolutePath();
        Assumptions.assumeTrue(java.nio.file.Files.isRegularFile(runtime), "Native LP integration fixture requires the mod-adapters verification init script");
        var urls = new ArrayList<java.net.URL>();
        urls.add(runtime.toUri().toURL());
        var libraries = runtime.getParent().getParent().getParent().resolve("verification/mod-command-permissions/server-game/config/luckperms/libs");
        try (var files = java.nio.file.Files.list(libraries)) {
            for (var library : files.filter(path -> path.toString().endsWith(".jar")).toList()) urls.add(library.toUri().toURL());
        }
        loader = new URLClassLoader(urls.toArray(java.net.URL[]::new), getClass().getClassLoader());
        var pluginType = Class.forName("me.lucko.luckperms.neoforge.LPNeoForgePlugin", true, loader);
        var plugin = mock(pluginType, RETURNS_DEEP_STUBS);
        var executorType = Class.forName("me.lucko.luckperms.neoforge.NeoForgeCommandExecutor", true, loader);
        Object executor = executorType.getConstructor(pluginType).newInstance(plugin);
        @SuppressWarnings("unchecked") var execute = (Command<CommandSourceStack>) executor;
        @SuppressWarnings("unchecked") var suggest = (SuggestionProvider<CommandSourceStack>) executor;
        if (replacementSuggestions != null) suggest = replacementSuggestions;
        for (String alias : List.of("lp", "luckperms", "perm", "perms", "permission", "permissions")) {
            dispatcher.register(Commands.literal(alias).executes(execute)
                    .then(Commands.argument("args", StringArgumentType.greedyString()).executes(execute).suggests(suggest)));
        }
        NativeCommandAdapters.expand(dispatcher);
        return executor;
    }

    @Test void realLuckPermsMetadataPublishesItsNestedCommandsAndNativeLeafPermissions() throws Exception {
        var executor = luckPerms();
        var catalog = PermissionSuggestions.commandPaths(dispatcher.getRoot());
        assertTrue(catalog.containsAll(Set.of("lp.user.info", "lp.user.permission.set", "lp.group.parent.add", "lp.track.append", "lp.log.search")));
        assertFalse(catalog.contains("lp.user.user.info"));
        assertEquals(Set.of("luckperms.user.info"), NativeCommandAdapters.luckPermsPermissions().get("user.info"));
        assertEquals(Set.of("luckperms.group.permission.set"), NativeCommandAdapters.luckPermsPermissions().get("group.permission.set"));
        assertSame(executor, dispatcher.getRoot().getChild("lp").getChild("user").getChild("user").getChild("info").getCommand());
    }

    private boolean allowed(String input) {
        var parsed = CommandGate.authorize(dispatcher.parse(input, source));
        return CommandGate.check(parsed.getContext().getSource(), input, parsed.getContext().build(input));
    }

    @Test void isolatedLuckPermsSubcommandAllowsOfflineNamesAndSelectorsWithoutRootOrSiblings() throws Exception {
        luckPerms();
        grants.add(CommandGate.node("lp.user.info"));
        assertTrue(allowed("lp user Alice info"));
        assertTrue(allowed("lp user @p info"));
        assertFalse(CommandGate.authorize(dispatcher.parse("lp user " + player.getUUID() + " info", source)).getReader().canRead(), "Native LP offline UUID syntax must remain parseable");
        assertTrue(allowed("lp user permission info"));
        assertTrue(allowed("lp u Alice i"));
        assertFalse(allowed("lp user Alice permission set example true"));
        assertFalse(allowed("lp group staff info"));
        assertFalse(allowed("lp"));
        assertFalse(allowed("luckperms user Alice info"));
        var tree = ClientCommandTreeTest.merge(dispatcher, source).getChild("lp");
        assertNotNull(tree);
        assertNull(tree.getCommand());
        assertNull(tree.getChild("args"), "Opaque native fallback must not expose siblings");
        assertNotNull(tree.getChild("user").getChild("user").getChild("info"));
        assertNull(tree.getChild("group"));
        assertTrue(CommandGate.canSuggestInput(source, "lp user Alice info"));
        assertFalse(CommandGate.canSuggestInput(source, "lp user Alice permission"));
    }

    @Test void nativeLuckPermsTokenizerPreventsQuotedAndMixedCaseFallbacksFromBypassingDenials() throws Exception {
        luckPerms();
        grants.add(CommandGate.node("lp"));
        denials.add(CommandGate.node("lp.user.permission.set"));
        for (String input : List.of("lp user Alice permission set test true", "lp USER Alice PERMISSION SET test true",
                "lp \"user\" \"Alice\" \"permission\" \"set\" test true")) {
            assertFalse(allowed(input), input);
        }
        assertFalse(allowed("lp u Alice p set test true"));
        assertTrue(allowed("lp user Alice info"));
        assertEquals(Optional.of("lp.user.info"), NativeCommandAdapters.resolve("lp", "lp user \"permission set\" info"));
    }

    @Test void serverSuggestionsKeepTheChatSlashAndOmitForbiddenNativeSiblings() throws Exception {
        luckPerms();
        grants.add(CommandGate.node("lp.user.info"));
        String input = "/lp user Alice ";
        var reader = new com.mojang.brigadier.StringReader(input);
        reader.skip();
        var parsed = CommandGate.authorize(dispatcher.parse(reader, source));
        assertSame(elevated, parsed.getContext().getSource());
        assertEquals(1, parsed.getContext().getRange().getStart());
        var range = com.mojang.brigadier.context.StringRange.at(input.length());
        var choices = new com.mojang.brigadier.suggestion.Suggestions(range, List.of(
                new com.mojang.brigadier.suggestion.Suggestion(range, "info"),
                new com.mojang.brigadier.suggestion.Suggestion(range, "permission"),
                new com.mojang.brigadier.suggestion.Suggestion(range, "parent")));
        var filtered = CommandGate.filterNativeSuggestions(parsed, choices);
        assertEquals(List.of("info"), filtered.getList().stream().map(com.mojang.brigadier.suggestion.Suggestion::getText).toList());
        assertEquals("/lp user Alice info", filtered.getList().getFirst().apply(input));
    }

    @Test void nativeSuggestionDelegatesReceiveScopedAuthorityAndKeepOriginalReplacementOffsets() throws Exception {
        luckPerms((context, builder) -> {
            assertTrue(CommandGate.authorizesPermission(player, "example.command"));
            assertTrue(builder.getInput().startsWith("/lp user Alice "));
            var tail = builder.createOffset(builder.getInput().lastIndexOf(' ') + 1);
            tail.suggest("info"); tail.suggest("permission");
            return tail.buildFuture();
        });
        grants.add(CommandGate.node("lp.user.info"));
        @SuppressWarnings("unchecked") var argument = (com.mojang.brigadier.tree.ArgumentCommandNode<CommandSourceStack, ?>)
                dispatcher.getRoot().getChild("lp").getChild("args");
        for (String input : List.of("lp user Alice ", "/lp user Alice ")) {
            var reader = new com.mojang.brigadier.StringReader(input);
            if (input.startsWith("/")) reader.skip();
            var parsed = CommandGate.authorize(dispatcher.parse(reader, source));
            var context = parsed.getContext().build(input);
            var suggestions = argument.getCustomSuggestions().getSuggestions(context,
                    new com.mojang.brigadier.suggestion.SuggestionsBuilder(input, input.length())).join();
            assertEquals(List.of("info"), suggestions.getList().stream().map(com.mojang.brigadier.suggestion.Suggestion::getText).toList());
            assertEquals(input + "info", suggestions.getList().getFirst().apply(input));
        }
        assertFalse(CommandGate.authorizesPermission(player, "example.command"));
    }

    @Test void nativeConsumersAreGatedBeforeCommandEventsAndReceiveOnlyTheAuthorizedScope() throws Exception {
        luckPerms();
        var events = new AtomicInteger();
        Consumer<CommandEvent> listener = event -> {
            if (!event.getParseResults().getReader().getString().startsWith("lp")) return;
            assertTrue(CommandGate.authorizesPermission(player, "example.command"));
            var replacement = mock(CommandSourceStack.class);
            when(replacement.getServer()).thenReturn(server);
            dispatcher.register(Commands.literal("forbidden_native_child").executes(context -> 1));
            assertFalse(CommandGate.check(replacement, "forbidden_native_child", dispatcher.parse("forbidden_native_child", replacement)
                    .getContext().build("forbidden_native_child")), "Native handlers must retain the initiating player's permissions after replacing the source");
            events.incrementAndGet();
            event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, listener);
        doCallRealMethod().when(commands).performCommand(any(), anyString());
        try {
            commands.performCommand(dispatcher.parse("lp user Alice info", elevated), "lp user Alice info");
            assertEquals(0, events.get());
            grants.add(CommandGate.node("lp.user.info"));
            commands.performCommand(dispatcher.parse("lp user Alice info", source), "lp user Alice info");
            assertEquals(1, events.get());
            commands.performCommand(dispatcher.parse("lp user Alice permission set test true", elevated), "lp user Alice permission set test true");
            assertEquals(1, events.get());
        } finally { NeoForge.EVENT_BUS.unregister(listener); }
        assertFalse(CommandGate.authorizesPermission(player, "example.command"));
    }

    @Test void cplotsRealCommandChecksAcceptTheirBranchWithoutChangingCreativeOrPacketAuthority() throws Exception {
        Class<?> base;
        try { base = Class.forName("com.ashley.cplots.command.CPlotsCommandBase"); }
        catch (ClassNotFoundException unavailable) { Assumptions.abort("CPlots integration fixture not enabled"); return; }
        var reload = base.getDeclaredMethod("reload");
        reload.setAccessible(true);
        @SuppressWarnings("unchecked") var branch = (ArgumentBuilder<CommandSourceStack, ?>) reload.invoke(null);
        dispatcher.register(Commands.literal("cplots").then(branch));
        var plots = Class.forName("com.ashley.cplots.command.PlotCommands");
        var administrator = plots.getDeclaredMethod("administrator", CommandSourceStack.class);
        administrator.setAccessible(true);
        var packet = Class.forName("com.ashley.cplots.packet.PacketAccess")
                .getMethod("isAdministrator", net.minecraft.world.entity.player.Player.class);
        assertFalse((Boolean) packet.invoke(null, player));
        assertFalse(CommandGate.canUse(dispatcher.getRoot().getChild("cplots").getChild("reload"), source));
        grants.add(CommandGate.node("cplots.reload"));
        assertTrue(CommandGate.canUse(dispatcher.getRoot().getChild("cplots").getChild("reload"), source));
        assertTrue(CommandGate.queryCommand(elevated, "cplots reload", () -> {
            try {
                assertFalse((Boolean) packet.invoke(null, player));
                return (Boolean) administrator.invoke(null, elevated);
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        }));
        assertFalse(player.isCreative());
        assertFalse((Boolean) administrator.invoke(null, elevated));
        assertFalse((Boolean) packet.invoke(null, player));
        grants.clear();
        assertFalse(CommandGate.canUse(dispatcher.getRoot().getChild("cplots").getChild("reload"), source));
    }

    private static Object call(Object target, String method) throws Exception {
        var member = target.getClass().getMethod(method);
        if (!member.canAccess(target)) member.setAccessible(true);
        return member.invoke(target);
    }

    @Test void realWorldEditMetadataExposesGroupedCommandsAndKeepsItsNativeCallback() throws Exception {
        Class<?> wrapper;
        try { wrapper = Class.forName("com.sk89q.worldedit.neoforge.CommandWrapper"); }
        catch (ClassNotFoundException unavailable) { Assumptions.abort("WorldEdit integration fixture not enabled"); return; }
        var worldEdit = Class.forName("com.sk89q.worldedit.WorldEdit").getMethod("getInstance").invoke(null);
        var manager = call(call(call(worldEdit, "getPlatformManager"), "getPlatformCommandManager"), "getCommandManager");
        var commandType = Class.forName("org.enginehub.piston.Command");
        var register = wrapper.getMethod("register", CommandDispatcher.class, commandType);
        try (var nativeCommands = (java.util.stream.Stream<?>) call(manager, "getAllCommands")) {
            for (Object command : nativeCommands.toList()) register.invoke(null, dispatcher, command);
        }
        NativeCommandAdapters.expand(dispatcher);
        var paths = PermissionSuggestions.commandPaths(dispatcher.getRoot());
        assertTrue(paths.contains("brush.sphere"), () -> "No brush metadata: " + paths);
        assertTrue(paths.contains("schematic.load"));
        assertTrue(paths.contains("schematic.save"));
        assertTrue(paths.contains("brush.paint.set"));
        assertTrue(paths.contains("brush.apply.set"));
        assertEquals(Optional.of("brush.sphere"), NativeCommandAdapters.resolve("brush", "brush \"sphere\" stone 2"));
        assertEquals(Optional.of("schematic.load"), NativeCommandAdapters.resolve("schematic", "schematic load \"save this file\""));
        for (String input : List.of("brush paint sphere set stone", "brush paint sphere 5 set stone", "brush paint sphere 5 20 set stone"))
            assertEquals(Optional.of("brush.paint.set"), NativeCommandAdapters.resolve("brush", input), input);
        var fake = wrapper.getField("FAKE_COMMAND").get(null);
        assertSame(fake, dispatcher.getRoot().getChild("brush").getChild("sphere").getCommand());
        assertSame(fake, dispatcher.getRoot().getChild("brush").getChild("sphere").getChild("arguments").getCommand());
        grants.add(CommandGate.node("brush.sphere"));
        assertTrue(CommandGate.canSuggestInput(source, "brush sphere"));
        assertFalse(CommandGate.canSuggestInput(source, "brush cylinder"));
        grants.clear(); grants.add(CommandGate.node("brush")); denials.add(CommandGate.node("brush.sphere"));
        assertFalse(allowed("brush \"sphere\" stone 2"));
        assertFalse(allowed("brush s stone 2"));
    }

    @Test void luckPermsBridgeDerivesOnlyTheGrantedLeafAndHonorsLiveNativeDenialsWithoutItsOwnMarker() throws Exception {
        luckPerms();
        grants.add(CommandGate.node("lp.user.info"));
        var api = mock(net.luckperms.api.LuckPerms.class, RETURNS_DEEP_STUBS);
        var user = mock(net.luckperms.api.model.user.User.class, RETURNS_DEEP_STUBS);
        var data = mock(net.luckperms.api.cacheddata.CachedPermissionData.class);
        var nativeData = mock(net.luckperms.api.cacheddata.CachedPermissionData.class);
        var options = mock(net.luckperms.api.query.QueryOptions.class);
        var baseline = mock(net.luckperms.api.query.QueryOptions.class);
        var context = mock(net.luckperms.api.context.ImmutableContextSet.class);
        var nativeContext = mock(net.luckperms.api.context.MutableContextSet.class);
        var query = mock(net.luckperms.api.query.QueryOptions.Builder.class, RETURNS_SELF);
        when(options.context()).thenReturn(context);
        when(context.mutableCopy()).thenReturn(nativeContext);
        when(options.toBuilder()).thenReturn(query);
        when(query.build()).thenReturn(baseline);
        when(api.getUserManager().getUser(player.getUUID())).thenReturn(user);
        when(api.getContextManager().getQueryOptions(user)).thenReturn(Optional.of(options));
        when(user.getCachedData().getPermissionData(options)).thenReturn(data);
        when(user.getCachedData().getPermissionData(baseline)).thenReturn(nativeData);
        when(data.checkPermission(anyString())).thenAnswer(call -> grants.contains(call.getArgument(0))
                ? net.luckperms.api.util.Tristate.TRUE : net.luckperms.api.util.Tristate.UNDEFINED);
        when(nativeData.checkPermission(anyString())).thenReturn(net.luckperms.api.util.Tristate.UNDEFINED);
        var builder = mock(net.luckperms.api.node.types.PermissionNode.Builder.class, RETURNS_SELF);
        var node = mock(net.luckperms.api.node.types.PermissionNode.class);
        when(api.getNodeBuilderRegistry().forPermission()).thenReturn(builder);
        when(builder.build()).thenReturn(node);
        when(user.transientData().add(node)).thenReturn(net.luckperms.api.model.data.DataMutateResult.SUCCESS);
        var bridge = new NativeCommandBridge(() -> api);
        bridge.start();
        try {
            bridge.update(player.getUUID());
            verify(builder).permission("luckperms.user.info");
            verify(builder, never()).permission("luckperms.*");
            verify(builder, never()).permission("luckperms.user.permission.set");
            verify(nativeContext).removeAll("cse-command-authority");
            verify(query).context(nativeContext);
            verify(user.transientData()).add(node);
            // A newly denied native node must be visible even while our previous derived node is still installed.
            when(nativeData.checkPermission("luckperms.user.info")).thenReturn(net.luckperms.api.util.Tristate.FALSE);
            bridge.update(player.getUUID());
            verify(user.transientData()).remove(node);
            verify(user.transientData(), times(1)).add(node);
            verify(user, never()).data();
            verify(api.getUserManager(), never()).saveUser(any());
        } finally { bridge.close(); }
    }
}
