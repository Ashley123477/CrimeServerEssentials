package uk.co.crimecraft.crimeserveressentials.permission;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.Function;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.context.ContextCalculator;
import net.luckperms.api.context.ContextConsumer;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.Node;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.bus.api.EventPriority;

/** LuckPerms commands execute asynchronously and check their own API, outside the command-source level. */
public final class NativeCommandBridge {
    private static final String CONTEXT = "cse-command-authority";
    private static final List<String> ALIASES = List.of("luckperms", "lp", "perm", "perms", "permission", "permissions");
    private static NativeCommandBridge active;
    private final Supplier<LuckPerms> provider;
    private final Function<String,String> commandOwner;
    private final Map<UUID, Owned> owned = new HashMap<>();
    private record Owned(User user, java.util.Set<Node> nodes) {}
    private final ContextCalculator<ServerPlayer> calculator = new ContextCalculator<>() {
        @Override public void calculate(ServerPlayer player, ContextConsumer consumer) { consumer.accept(CONTEXT, "true"); }
    };
    private LuckPerms api;

    NativeCommandBridge(Supplier<LuckPerms> provider) { this(provider,CommandOwnership::modId); }
    NativeCommandBridge(Supplier<LuckPerms> provider,Function<String,String> commandOwner) {
        this.provider = provider;this.commandOwner=commandOwner;
    }

    public static void register(IEventBus bus) {
        var bridge = new NativeCommandBridge(LuckPermsProvider::get);
        active = bridge;
        bus.addListener((ServerStartingEvent event) -> { active = bridge; bridge.start(); });
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> { if (event.getEntity() instanceof ServerPlayer player) sync(player); });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> bridge.release(event.getEntity().getUUID()));
        // LuckPerms closes its asynchronous scheduler during ServerStoppingEvent.
        bus.addListener(EventPriority.HIGHEST, (ServerStoppingEvent event) -> bridge.close());
        bus.addListener((ServerStoppedEvent event) -> { bridge.close(); if (active == bridge) active = null; });
    }

    void start() {
        api = provider.get();
        api.getContextManager().registerCalculator(calculator);
    }

    public static void sync(ServerPlayer player) { if (active != null && active.api != null) active.update(player.getUUID()); }

    void update(UUID uuid) {
        if (api == null) return;
        var user = api.getUserManager().getUser(uuid);
        var options = user == null ? java.util.Optional.<net.luckperms.api.query.QueryOptions>empty()
                : api.getContextManager().getQueryOptions(user);
        var desired = new java.util.HashSet<Node>();
        if (options.isPresent()) {
            var data = user.getCachedData().getPermissionData(options.get());
            if (ALIASES.stream().anyMatch(root -> CommandPermissionGrants.allowed(data,root,commandOwner))) {
                desired.add(api.getNodeBuilderRegistry().forPermission().permission("luckperms.*")
                        .withContext(options.get().context()).withContext(CONTEXT, "true").build());
            } else if (!NativeCommandAdapters.luckPermsPermissions().isEmpty()) {
                var nativeContext = options.get().context().mutableCopy();
                nativeContext.removeAll(CONTEXT);
                var nativeOptions = options.get().toBuilder().context(nativeContext).build();
                var nativeData = user.getCachedData().getPermissionData(nativeOptions);
                for (var entry : NativeCommandAdapters.luckPermsPermissions().entrySet()) {
                    if (ALIASES.stream().noneMatch(root -> CommandPermissionGrants.allowed(data, root, root + "." + entry.getKey(), commandOwner))) continue;
                    for (String permission : entry.getValue()) {
                        // Exclude our marker when checking native denials, so a prior derived grant cannot hide a new denial.
                        if (nativeData.checkPermission(permission) == net.luckperms.api.util.Tristate.FALSE) continue;
                        desired.add(api.getNodeBuilderRegistry().forPermission().permission(permission)
                                .withContext(options.get().context()).withContext(CONTEXT, "true").build());
                    }
                }
            }
        }
        var existing = owned.get(uuid);
        if (existing != null && existing.user == user && existing.nodes.equals(desired)) return;
        release(uuid);
        var added = new java.util.HashSet<Node>();
        for (var node : desired) if (user.transientData().add(node).wasSuccessful()) added.add(node);
        if (!added.isEmpty()) owned.put(uuid, new Owned(user, java.util.Set.copyOf(added)));
    }

    void release(UUID uuid) {
        var existing = owned.remove(uuid);
        if (existing != null) for (var node : existing.nodes) existing.user.transientData().remove(node);
    }

    void close() {
        for (UUID uuid : List.copyOf(owned.keySet())) release(uuid);
        if (api != null) api.getContextManager().unregisterCalculator(calculator);
        api = null;
    }
}
