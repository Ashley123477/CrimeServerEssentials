package uk.co.crimecraft.crimeserveressentials.permission;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;
import uk.co.crimecraft.crimeserveressentials.module.chat.ChatModule;

/** Publish discoverable node names to LuckPerms through NeoForge, without granting them. */
public final class PermissionSuggestions {
    private PermissionSuggestions() {}

    public static void register(IEventBus bus) {
        bus.addListener((PermissionGatherEvent.Nodes event) -> {
            var server = ServerLifecycleHooks.getCurrentServer();
            var roots = server == null ? List.<String>of() : server.getCommands().getDispatcher().getRoot()
                    .getChildren().stream().map(node -> node.getName()).toList();
            var commands = server == null ? roots : commandPaths(server.getCommands().getDispatcher().getRoot());
            var chat = ChatModule.activeService();
            var tags = chat == null ? List.<String>of() : chat.catalog().search("").stream().map(tag -> tag.id()).toList();
            gather(event, commands, tags, CommandOwnership.commandMods());
        });
    }

    static Set<String> commandPaths(com.mojang.brigadier.tree.RootCommandNode<?> tree) {
        return new CommandPaths(tree).all().stream().map(CommandPaths.Path::name)
                .collect(java.util.stream.Collectors.toSet());
    }

    static Set<String> names(Collection<String> commandRoots, Collection<String> tags) {
        return names(commandRoots,tags,List.of());
    }

    static Set<String> names(Collection<String> commandRoots, Collection<String> tags, Collection<String> commandMods) {
        var names = new TreeSet<String>();
        for (String suffix : List.of(
                "fly", "speed.fly", "speed.walk", "heal", "feed", "repair",
                "time.day", "time.night", "time.midnight", "time.noon",
                "spawnmob", "spawnmob.others", "spawnmob.stack",
                "chat.color", "chat.format", "nick", "nick.color", "nick.format", "nick.others",
                "tags", "tags.search", "afk", "afk.exempt", "nametag.prefix",
                "anvil", "workbench", "furnace", "burn", "cartographytable", "grindstone", "loom", "smithingtable", "stonecutter",
                "invsee", "invsee.offline", "invsee.curios", "invsee.edit",
                "enderchest", "enderchest.others", "enderchest.others.edit", "enderchest.others.offline",
                "broadcast", "broadcast.screen", "reload", "alts.notify", "alts.view", "alts.review",
                "feed.cooldown.bypass", "clearinventory", "clearinventory.others", "disposal", "exp", "exp.others",
                "hat", "itemdb", "itemname", "itemlore", "firework",
                "god", "god.others", "freeze", "freeze.others", "freeze.exempt", "vanish", "vanish.others", "vanish.see",
                "kill", "kill.others", "sudo", "sudo.exempt", "near", "list", "seen", "tpoffline", "top", "setspawn", "spawn", "spawn.others", "discord", "back",
                "warn", "warn.exempt", "warnings", "warnings.gui", "ban", "ban.exempt", "banip", "banip.exempt",
                "tempban", "tempban.exempt", "tempbanip", "tempbanip.exempt", "unban", "unbanip",
                "msg", "reply", "ignore", "mute", "mute.exempt", "msgtoggle", "socialspy",
                "dossier.notes", "dossier.notes.add", "dossier.notes.correct", "dossier.notes.withdraw",
                "lag", "lag.profile", "doctor", "doctor.alerts",
                "audit.lookup", "audit.inspect", "audit.rollback", "audit.restore", "audit.purge",
                "audit.quarantine.view", "audit.quarantine.export", "audit.quarantine.acknowledge",
                "snapshots.view", "snapshots.restore", "snapshots.copy",
                "disclaimer", "disclaimer.bypass", "disclaimer.reset", "licence.admin", "licence.ae2_processors")) {
            names.add(Permissions.PREFIX + suffix);
        }
        for (String suffix : List.of("fly", "speed.fly", "speed.walk", "heal", "feed", "repair"))
            names.add(Permissions.others(Permissions.PREFIX + suffix));
        for (var mode : net.minecraft.world.level.GameType.values()) {
            names.add(Permissions.gamemode(mode));
            names.add(Permissions.others(Permissions.gamemode(mode)));
        }
        commandRoots.forEach(root -> names.add(CommandGate.node(root)));
        commandMods.forEach(mod -> names.add(CommandGate.modNode(mod)));
        tags.forEach(tag -> names.add(Permissions.tag(tag)));
        return Set.copyOf(names);
    }

    static void gather(PermissionGatherEvent.Nodes event, Collection<String> commandRoots, Collection<String> tags) {
        gather(event,commandRoots,tags,List.of());
    }

    static void gather(PermissionGatherEvent.Nodes event, Collection<String> commandRoots, Collection<String> tags,
                       Collection<String> commandMods) {
        var registered = new java.util.HashSet<String>();
        event.getNodes().forEach(node -> registered.add(node.getNodeName()));
        for (String name : names(commandRoots, tags, commandMods)) {
            if (registered.add(name)) event.addNodes(new PermissionNode<>("crimeserveressentials",
                    name.substring(Permissions.PREFIX.length()), PermissionTypes.BOOLEAN, (player, uuid, context) -> false));
        }
    }
}
