package uk.co.crimecraft.crimeserveressentials.permission;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import com.mojang.brigadier.ParseResults;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Default-deny command authority, with player identity retained for execution. */
public final class CommandGate {
    private static CommandGate active;
    private static final ThreadLocal<UUID> INITIATOR = new ThreadLocal<>();
    private final PermissionService permissions;
    private record Visibility(Set<CommandPaths.Path> paths, long treeVersion) {}
    private final Map<UUID, Visibility> visible = new HashMap<>();
    private CommandPaths paths;
    private RootCommandNode<?> indexedTree;
    private CommandTreeState indexedState;
    private long treeVersion;
    private int treeEvaluations;
    private static final ThreadLocal<Authority> AUTHORITY = new ThreadLocal<>();
    private record Authority(UUID player, CommandPaths.Path path) {}

    CommandGate(PermissionService permissions) { this.permissions = permissions; }

    public static String node(String command) { return Permissions.PREFIX + "command." + command; }
    public static String modNode(String mod) { return node(mod)+".*"; }

    public static void register(PermissionService permissions, IEventBus bus) {
        var gate = new CommandGate(permissions);
        active = gate;
        // Fail-open while active==null, so re-arm for every server start (a second singleplayer/LAN world in one session).
        bus.addListener((net.neoforged.neoforge.event.server.ServerAboutToStartEvent event) -> active = gate);
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> gate.visible.remove(event.getEntity().getUUID()));
        bus.addListener((ServerStoppedEvent event) -> { gate.visible.clear(); gate.paths = null; gate.indexedTree = null; gate.indexedState = null; if (active == gate) active = null; });
        bus.addListener((ServerTickEvent.Post event) -> {
            if (event.getServer().getTickCount() % 20 != 0) return;
            var commands = event.getServer().getCommands();
            gate.refreshIndex(commands.getDispatcher().getRoot());
            for (var player : event.getServer().getPlayerList().getPlayers()) {
                NativeCommandBridge.sync(player);
                var allowed = new HashSet<CommandPaths.Path>();
                for (var path : gate.paths.all()) {
                    if (gate.granted(player.getUUID(), path)) allowed.add(path);
                }
                var visibility = new Visibility(Set.copyOf(allowed), gate.treeVersion);
                if (!visibility.equals(gate.visible.put(player.getUUID(), visibility))) commands.sendCommands(player);
            }
        });
    }

    boolean allows(CommandSourceStack source, String root) {
        return allows(source, new CommandPaths.Path(root));
    }

    private boolean granted(UUID player, CommandPaths.Path path) {
        return path.name().equals(path.root()) ? permissions.has(player, node(path.root()))
                : permissions.hasCommand(player, path.root(), path.name());
    }

    private boolean allows(CommandSourceStack source, CommandPaths.Path path) {
        if (QuestCommandAuthority.allows(source)) return true;
        if (automation(source)) return true;
        // Server automation keeps its native rules; player OP status never bypasses this gate.
        var player = source.getEntity() instanceof ServerPlayer value ? value : null;
        UUID actor = INITIATOR.get();
        UUID scheduled = ScheduledCommandActor.sourceActor(source);
        if (scheduled != null && !granted(scheduled, path)) return false;
        if (actor == null) actor = QuestCommandAuthority.initiator(source);
        if (actor != null && (player == null || !actor.equals(player.getUUID())) && !granted(actor, path)) return false;
        return player == null || granted(player.getUUID(), path);
    }

    /** Keep the original player's authority when execute/functions replace the source entity. */
    public static void runQueue(CommandSourceStack source, Runnable action) {
        UUID previous = INITIATOR.get();
        if (previous == null) {
            var actor = ScheduledCommandActor.sourceActor(source);
            if (actor != null) INITIATOR.set(actor);
            else if (!automation(source) && source.getEntity() instanceof ServerPlayer player) INITIATOR.set(player.getUUID());
        }
        try { action.run(); }
        finally { if (previous == null) INITIATOR.remove(); else INITIATOR.set(previous); }
    }

    /** Authority belongs to one executable command, never to all work sharing its queue. */
    public static void execute(CommandSourceStack source, String input, Runnable action) {
        commandScope(source, input, () -> { QuestCommandAuthority.enterExecutable(source); action.run(); });
    }

    public static void commandScope(CommandSourceStack source, String input, Runnable action) {
        queryCommand(source, input, () -> { action.run(); return null; });
    }

    public static <T> T queryCommand(CommandSourceStack source, String input, Supplier<T> action) {
        if (QuestCommandAuthority.allows(source) || automation(source)) {
            return withoutAuthority(action);
        }
        return withAuthority(source, active == null ? new CommandPaths.Path(input.split(" ", 2)[0])
                : active.scopePath(source, input), action);
    }

    /** A partial native command may navigate toward a grant without authorizing its parent callback. */
    public static <T> T querySuggestions(CommandSourceStack source, String input, Supplier<T> action) {
        var path = suggestionPath(source, input);
        var authority = path == null || active == null ? null : active.traversalAuthority(source, path);
        return authority == null ? withoutAuthority(action) : withAuthority(source, authority, action);
    }

    public static boolean canSuggestInput(CommandSourceStack source, String input) {
        if (active == null || !(source.getEntity() instanceof ServerPlayer)) return true;
        var path = suggestionPath(source, input);
        return path != null && active.traversalAuthority(source, path) != null;
    }

    public static com.mojang.brigadier.suggestion.Suggestions filterNativeSuggestions(ParseResults<CommandSourceStack> parsed,
            com.mojang.brigadier.suggestion.Suggestions suggestions) {
        var source = parsed.getContext().getSource();
        if (active == null || !(source.getEntity() instanceof ServerPlayer)) return suggestions;
        int start = parsed.getContext().getRange().getStart();
        String input = parsed.getReader().getString();
        if (!NativeCommandAdapters.adapted(input.substring(start).split(" ", 2)[0])) return suggestions;
        return com.mojang.brigadier.suggestion.Suggestions.create(input, suggestions.getList().stream()
                .filter(suggestion -> canSuggestInput(source, suggestion.apply(input).substring(start))).toList());
    }

    private static CommandPaths.Path suggestionPath(CommandSourceStack source, String input) {
        String root = input.split(" ", 2)[0];
        var nativePath = NativeCommandAdapters.resolve(root, input);
        if (nativePath != null) return nativePath.map(path -> new CommandPaths.Path(root, path)).orElse(null);
        return active == null ? new CommandPaths.Path(root) : active.scopePath(source, input);
    }

    public static <T> T withoutAuthority(Supplier<T> action) {
        var previous = AUTHORITY.get();
        AUTHORITY.remove();
        try { return action.get(); }
        finally { if (previous != null) AUTHORITY.set(previous); }
    }

    private static boolean automation(CommandSourceStack source) {
        return INITIATOR.get() == null && QuestCommandAuthority.initiator(source) == null
                && ScheduledCommandActor.sourceActor(source) == null
                && source.source instanceof net.minecraft.world.level.BaseCommandBlock
                && source.hasPermission(2) && source.getServer() != null && source.getServer().isSameThread();
    }

    /**
     * Command blocks run as trusted automation, so their command text must only come from someone vanilla would let
     * use the command block screen (creative and native OP level 2). A player command that loads command-block data
     * (setblock, fill, data, clone, summon, including via execute or functions) is otherwise untrusted.
     */
    public static boolean untrustedCommandBlockWrite(net.minecraft.server.MinecraftServer server) {
        UUID actor = INITIATOR.get();
        if (actor == null) return false; // console, automation and world loading
        var player = server == null ? null : server.getPlayerList().getPlayer(actor);
        return player == null || !player.canUseGameMasterBlocks();
    }

    public static UUID schedulingActor(CommandSourceStack source) {
        if (QuestCommandAuthority.allows(source) || automation(source)) return null;
        UUID actor = ScheduledCommandActor.sourceActor(source);
        if (actor == null) actor = INITIATOR.get();
        if (actor == null) actor = QuestCommandAuthority.initiator(source);
        return actor != null ? actor : source.getEntity() instanceof ServerPlayer player ? player.getUUID() : null;
    }

    public static CommandSourceStack retainFunctionActor(CommandSourceStack source) {
        if (QuestCommandAuthority.allows(source)) return source;
        var actor = schedulingActor(source);
        return actor == null || ScheduledCommandActor.sourceActor(source) != null ? source
                : source.withSource(new ScheduledCommandActor.Output(source.source, actor));
    }

    public static void asInitiator(UUID actor, Runnable action) {
        var previous = INITIATOR.get();
        if (actor == null) INITIATOR.remove(); else INITIATOR.set(actor);
        try { action.run(); }
        finally { if (previous == null) INITIATOR.remove(); else INITIATOR.set(previous); }
    }

    private static <T> T withAuthority(CommandSourceStack source, CommandPaths.Path path, Supplier<T> action) {
        var previous = AUTHORITY.get();
        if (source.getEntity() instanceof ServerPlayer player) AUTHORITY.set(new Authority(player.getUUID(), path));
        else AUTHORITY.remove();
        try { return action.get(); }
        finally { if (previous == null) AUTHORITY.remove(); else AUTHORITY.set(previous); }
    }

    /** Reparse authorized roots with a privileged command source, without changing the player's OP state. */
    public static ParseResults<CommandSourceStack> authorize(ParseResults<CommandSourceStack> parsed) {
        if (active == null || QuestCommandAuthority.allows(parsed.getContext().getSource())) return parsed;
        var source = parsed.getContext().getSource();
        if (automation(source)) return parsed;
        if (!(source.getEntity() instanceof ServerPlayer player)) return parsed;
        String input = parsed.getReader().getString();
        int start = parsed.getContext().getRange().getStart();
        String root = input.substring(start).split(" ", 2)[0];
        var path = active.traversalAuthority(source, new CommandPaths.Path(root));
        if (path == null) return parsed;
        NativeCommandBridge.sync(player);
        var elevated = source.withPermission(4);
        return withAuthority(elevated, path, () -> {
            var reader = new com.mojang.brigadier.StringReader(input);
            reader.setCursor(start);
            return source.getServer().getCommands().getDispatcher().parse(reader, elevated);
        });
    }

    private CommandPaths.Path scopePath(CommandSourceStack source, String input) {
        var root = new CommandPaths.Path(input.split(" ", 2)[0]);
        if (!(source.getEntity() instanceof ServerPlayer) || source.getServer() == null || source.getServer().getCommands() == null) return root;
        var index = paths(source);
        var authority = traversalAuthority(source, root);
        if (authority == null) return root;
        var parsed = withAuthority(source, authority, () -> source.getServer().getCommands().getDispatcher()
                .parse(input, source.withPermission(4)));
        var required = index.required(parsed.getContext().build(input));
        return required.isEmpty() ? root : required.getFirst().stream().filter(path -> allows(source, path)).findFirst().orElse(root);
    }

    /** Standard NeoForge boolean permission checks for the acting player can use command authority. */
    public static boolean authorizesPermission(ServerPlayer player, String node) {
        return authorizesPermission(player.getUUID(), node);
    }

    /** Optional adapters may replace only a command's private admin predicate, for its acting player. */
    public static boolean authorizesCommand(ServerPlayer player, String root) {
        var authority = AUTHORITY.get();
        return authority != null && authority.path.root().equals(root)
                && authorizesPermission(player, root + ".command");
    }

    public static boolean allowsWholeRoot(CommandSourceStack source, String root) {
        return active == null || active.allows(source, root);
    }

    static boolean authorizesPermission(UUID player, String node) {
        var authority = AUTHORITY.get();
        return active != null && authority != null && authority.player.equals(player)
                && !CommandPermissionRules.protectedFeature(node)
                && !node.startsWith(Permissions.PREFIX + "command.")
                && active.granted(player, authority.path);
    }

    /** A known mod adapter may also authorize its own tools outside command execution. */
    public static boolean authorizesModPermission(ServerPlayer player,String mod,String permission) {
        return active!=null&&permission.startsWith(mod+".")&&!CommandPermissionRules.protectedFeature(permission)
                &&active.permissions.has(player.getUUID(),modNode(mod));
    }

    private CommandPaths paths(CommandSourceStack source) {
        var tree = source.getServer().getCommands().getDispatcher().getRoot();
        if (treeEvaluations == 0 || tree != indexedTree) refreshIndex(tree);
        return paths;
    }

    private void refreshIndex(RootCommandNode<?> tree) {
        if (tree == indexedTree && indexedState != null && indexedState.unchanged()) return;
        indexedTree = tree;
        paths = new CommandPaths(tree);
        indexedState = CommandTreeState.capture(tree);
        treeVersion++;
    }

    /** Validate once per recursive client-tree copy, then reuse the same structural index. */
    public static void withTreeEvaluation(CommandSourceStack source, Runnable action) {
        queryTreeEvaluation(source, () -> { action.run(); return null; });
    }

    /** Help/catalog traversals use the same per-request scope; player permissions remain live. */
    public static <T> T queryTreeEvaluation(CommandSourceStack source, Supplier<T> action) {
        var gate = active;
        // Only server-player trees need our permission index. NeoForge also calls the same copier
        // for local client commands, whose ClientCommandSourceStack.getServer() deliberately throws.
        if (gate == null || !(source.getEntity() instanceof ServerPlayer)) return action.get();
        var server = source.getServer();
        if (server == null || server.getCommands() == null) return action.get();
        var tree = server.getCommands().getDispatcher().getRoot();
        if (gate.treeEvaluations == 0 || gate.indexedTree != tree) gate.refreshIndex(tree);
        gate.treeEvaluations++;
        try { return action.get(); }
        finally { gate.treeEvaluations--; }
    }

    /** Evaluate native requirements in the authorized player's command context; keep module/gameplay predicates. */
    public static boolean canUse(CommandNode<CommandSourceStack> node, CommandSourceStack source) {
        if (QuestCommandAuthority.allows(source) || automation(source)) return withoutAuthority(() -> node.canUse(source));
        if (active == null || !(source.getEntity() instanceof ServerPlayer) || source.getServer() == null
                || source.getServer().getCommands() == null) return node.canUse(source);
        var candidates = active.paths(source).at(node);
        for (var path : candidates) {
            var authority = active.traversalAuthority(source, path);
            if (authority != null && withAuthority(source, authority, () -> node.canUse(source.withPermission(4)))) return true;
        }
        return candidates.isEmpty() && node.canUse(source);
    }

    private CommandPaths.Path traversalAuthority(CommandSourceStack source, CommandPaths.Path path) {
        if (allows(source, path)) return path;
        for (var descendant : paths(source).below(path)) if (allows(source, descendant)) return descendant;
        return null;
    }

    /** Ancestors of granted branches are navigable, but their callbacks remain forbidden. */
    public static boolean allowsExecution(CommandNode<?> node, CommandSourceStack source) {
        if (active == null || !(source.getEntity() instanceof ServerPlayer) || source.getServer() == null
                || source.getServer().getCommands() == null || QuestCommandAuthority.allows(source) || automation(source)) return true;
        var candidates = active.paths(source).at(node);
        return candidates.isEmpty() || candidates.stream().anyMatch(path -> active.allows(source, path));
    }

    private static boolean isRoot(CommandNode<?> node, CommandSourceStack source) {
        var server = source.getServer();
        var commands = server == null ? null : server.getCommands();
        return commands != null && commands.getDispatcher().getRoot().getChild(node.getName()) == node;
    }

    public static boolean allowsRoot(CommandSourceStack source, String root) {
        if (active == null || QuestCommandAuthority.allows(source) || automation(source) || !(source.getEntity() instanceof ServerPlayer player)) return true;
        if (source.getServer() == null || source.getServer().getCommands() == null) return active.permissions.has(player, node(root));
        return active.traversalAuthority(source, new CommandPaths.Path(root)) != null;
    }

    /** Used by command-tree synchronization and help visibility. */
    public static boolean allowsNode(CommandNode<?> node, Object source) {
        return active == null || !(source instanceof CommandSourceStack stack)
                || !(stack.getEntity() instanceof ServerPlayer)
                || !isRoot(node, stack) || allowsRoot(stack, node.getName());
    }

    /** Recheck parsed/cached commands, including redirects and execute ... run chains. */
    String missing(CommandSourceStack source, String input, CommandContext<?> context) {
        if (QuestCommandAuthority.allows(source)) return null;
        if (!(source.getEntity() instanceof ServerPlayer) && INITIATOR.get() == null
                && QuestCommandAuthority.initiator(source) == null && ScheduledCommandActor.sourceActor(source) == null) return null;
        var required = paths(source).required(context);
        if (required.isEmpty()) {
            String root = input.split(" ", 2)[0];
            return root.isEmpty() || allows(source, root) ? null : node(root);
        }
        for (var candidates : required) {
            if (candidates.isEmpty()) return node(input.split(" ", 2)[0]);
            if (candidates.stream().anyMatch(path -> allows(source, path))) continue;
            var path = candidates.iterator().next();
            return node(traversalAuthority(source, new CommandPaths.Path(path.root())) == null ? path.root() : path.name());
        }
        return null;
    }

    public static boolean check(CommandSourceStack source, String input, CommandContext<?> context) {
        String missing = active == null ? null : active.missing(source, input, context);
        if (missing == null) return true;
        source.sendFailure(Component.literal("You do not have permission to use this command. Required: " + missing));
        return false;
    }
}
