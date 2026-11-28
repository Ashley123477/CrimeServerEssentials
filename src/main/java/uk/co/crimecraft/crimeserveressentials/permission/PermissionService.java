package uk.co.crimecraft.crimeserveressentials.permission;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.util.Tristate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.rcon.RconConsoleSource;
import net.minecraft.server.MinecraftServer;
import java.util.UUID;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.function.Function;

/** Every player check uses LuckPerms' online, context-aware cache; no disk IO or OP fallback. */
public final class PermissionService {
    private final Supplier<LuckPerms> provider;
    private final Function<String,String> commandOwner;

    public PermissionService() { this(LuckPermsProvider::get); }
    public PermissionService(Supplier<LuckPerms> provider) { this(provider,CommandOwnership::modId); }
    PermissionService(Supplier<LuckPerms> provider,Function<String,String> commandOwner) {
        this.provider = provider;this.commandOwner=commandOwner;
    }

    public boolean has(CommandSourceStack source, String node) {
        if (QuestCommandAuthority.allows(source) && source.hasPermission(2)
                && !CommandPermissionRules.roots(node).isEmpty()) return true;
        var actor = ScheduledCommandActor.sourceActor(source);
        if (actor != null) return has(actor, node);
        if (source.getEntity() instanceof ServerPlayer player) return has(player, node);
        // Only actual server consoles are trusted. Command blocks and arbitrary mod sources are denied.
        return source.source instanceof MinecraftServer || source.source instanceof RconConsoleSource;
    }

    public boolean has(ServerPlayer player, String node) { return has(player.getUUID(), node); }
    public Optional<String> meta(ServerPlayer player,String key){
        try{
            var api=provider.get();var user=api.getUserManager().getUser(player.getUUID());if(user==null)return Optional.empty();
            return api.getContextManager().getQueryOptions(user).flatMap(options->Optional.ofNullable(user.getCachedData().getMetaData(options).getMetaValue(key)));
        }catch(IllegalStateException unavailable){return Optional.empty();}
    }

    public String prefix(ServerPlayer player) {
        try {
            var api = provider.get();
            var user = api.getUserManager().getUser(player.getUUID());
            if (user == null) return "";
            var options = api.getContextManager().getQueryOptions(user);
            if (options.isEmpty()) return "";
            var prefix = user.getCachedData().getMetaData(options.get()).getPrefix();
            return prefix == null ? "" : prefix;
        } catch (IllegalStateException unavailable) {
            return "";
        }
    }

    /** Highest applicable inherited group weight; prefix priority is the fallback. */
    public int tabPriority(ServerPlayer player) {
        try {
            var api=provider.get();var user=api.getUserManager().getUser(player.getUUID());if(user==null)return 0;
            var options=api.getContextManager().getQueryOptions(user);if(options.isEmpty())return 0;
            var weight=user.getInheritedGroups(options.get()).stream().map(net.luckperms.api.model.group.Group::getWeight)
                    .filter(java.util.OptionalInt::isPresent).mapToInt(java.util.OptionalInt::getAsInt).max();
            if(weight.isPresent())return weight.getAsInt();
            return user.getCachedData().getMetaData(options.get()).getPrefixes().keySet().stream().mapToInt(Integer::intValue).max().orElse(0);
        }catch(IllegalStateException unavailable){return 0;}
    }

    public boolean has(UUID player, String node) {
        String commandPrefix=Permissions.PREFIX+"command.";
        if(node.startsWith(commandPrefix))return command(player,node.substring(commandPrefix.length()));
        // An explicit FALSE on a sub-permission (e.g. `enderchest.others`, `.others.edit`, `spawnmob.stack`)
        // is authoritative and must not fall through to the command grant. A legacy FALSE on a command's own
        // base node (e.g. `afk`) stays superseded by `command.<root>`, as documented for migrated configs.
        var explicit = tristate(player, node);
        if (explicit == Tristate.TRUE) return true;
        if (explicit == Tristate.FALSE && !CommandPermissionRules.baseNode(node)) return false;
        if (CommandGate.authorizesPermission(player, node)) return true;
        return CommandPermissionRules.roots(node).stream()
                .anyMatch(root -> command(player, root));
    }

    private boolean command(UUID player,String root) {
        return hasCommand(player, root, root);
    }

    /** The root is explicit so namespaces and roots containing dots retain their exact spelling. */
    public boolean hasCommand(UUID player, String root, String path) {
        if (!path.equals(root) && !path.startsWith(root + ".")) return false;
        try {
            var api=provider.get();var user=api.getUserManager().getUser(player);
            if(user==null)return false;
            return api.getContextManager().getQueryOptions(user)
                    .map(query->CommandPermissionGrants.allowed(user.getCachedData().getPermissionData(query),root,path,commandOwner))
                    .orElse(false);
        } catch(IllegalStateException unavailable) { return false; }
    }

    /**
     * A protection (e.g. {@code ban.exempt}) held by a moderation target who may be offline. Online targets use
     * their live contextual cache; offline targets are loaded from LuckPerms storage (bounded wait) and checked
     * with static/server contexts. Empty means LuckPerms could not answer, and callers must refuse the action.
     */
    public Optional<Boolean> targetHas(UUID target, ServerPlayer online, String node) {
        if (online != null) return Optional.of(has(online, node));
        try {
            var api = provider.get(); var manager = api.getUserManager();
            var user = manager.getUser(target); boolean loaded = false;
            if (user == null) {
                try { user = manager.loadUser(target).get(OFFLINE_LOAD_SECONDS, java.util.concurrent.TimeUnit.SECONDS); loaded = true; }
                catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException failure) { return Optional.empty(); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return Optional.empty(); }
            }
            if (user == null) return Optional.empty();
            try {
                return Optional.of(user.getCachedData().getPermissionData(api.getContextManager().getStaticQueryOptions())
                        .checkPermission(node).asBoolean());
            } finally { if (loaded) manager.cleanupUser(user); }
        } catch (IllegalStateException unavailable) { return Optional.empty(); }
    }
    private static final long OFFLINE_LOAD_SECONDS = 5;

    /** Empty means unavailable, distinct from an authoritative FALSE/UNDEFINED result. */
    public Optional<Boolean> decision(UUID player, String node) {
        return rawDecision(player, node).map(Tristate::asBoolean);
    }

    /** Unavailable user, context or provider is treated as UNDEFINED (no explicit decision). */
    private Tristate tristate(UUID player, String node) {
        return rawDecision(player, node).orElse(Tristate.UNDEFINED);
    }

    private Optional<Tristate> rawDecision(UUID player, String node) {
        try {
            LuckPerms api = provider.get();
            var user = api.getUserManager().getUser(player);
            if (user == null) return Optional.empty();
            var options = api.getContextManager().getQueryOptions(user);
            // Missing online context must never silently grant a contextual permission globally.
            return options.map(query -> user.getCachedData().getPermissionData(query).checkPermission(node));
        } catch (IllegalStateException unavailable) {
            return Optional.empty();
        }
    }
}
