package uk.co.crimecraft.crimeserveressentials.permission;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PermissionSuggestionsTest {
    @Test void registeredLiteralPathsIncludeSubcommandsAndAliasesWithoutArgumentValuesOrRedirectLoops() {
        var dispatcher = new com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack>();
        var root = dispatcher.register(net.minecraft.commands.Commands.literal("crime")
                .then(net.minecraft.commands.Commands.literal("unstuck")
                        .then(net.minecraft.commands.Commands.literal("cancel")))
                .then(net.minecraft.commands.Commands.literal("team")
                        .then(net.minecraft.commands.Commands.argument("player", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .then(net.minecraft.commands.Commands.literal("view")))));
        dispatcher.register(net.minecraft.commands.Commands.literal("alias").redirect(root));
        dispatcher.register(net.minecraft.commands.Commands.literal("execute")
                .then(net.minecraft.commands.Commands.literal("run").redirect(dispatcher.getRoot())));
        var paths = PermissionSuggestions.commandPaths(dispatcher.getRoot());
        assertTrue(paths.containsAll(Set.of("crime", "crime.unstuck", "crime.unstuck.cancel", "crime.team.view",
                "alias.unstuck", "alias.unstuck.cancel", "alias.team.view", "execute.run")));
        assertFalse(paths.contains("crime.team.player"));
        assertFalse(paths.contains("execute.run.crime"));
        var event = new PermissionGatherEvent.Nodes();
        PermissionSuggestions.gather(event, paths, List.of());
        assertTrue(event.getNodes().stream().anyMatch(node -> node.getNodeName().equals(CommandGate.node("crime.unstuck.cancel"))));
    }

    @Test void exemptionsAndBypassesArePublishedBeforeTheyAreEverChecked() {
        var bus = BusBuilder.builder().build();
        PermissionSuggestions.register(bus);
        var event = new PermissionGatherEvent.Nodes();
        bus.post(event);
        var names = event.getNodes().stream().map(node -> node.getNodeName()).collect(Collectors.toSet());
        for (String suffix : List.of("afk.exempt", "freeze.exempt", "sudo.exempt", "mute.exempt", "warn.exempt",
                "ban.exempt", "banip.exempt", "tempban.exempt", "tempbanip.exempt", "feed.cooldown.bypass", "disclaimer.bypass"))
            assertTrue(names.contains(Permissions.PREFIX + suffix), suffix);
    }

    @Test void catalogIncludesTargetingStyleAndAdministrativePermissions() {
        var names = PermissionSuggestions.names(List.of(), List.of());
        assertTrue(names.containsAll(Set.of(Permissions.CHAT_COLOR, Permissions.NICK_COLOR, Permissions.NICK_FORMAT,
                Permissions.SPAWN_MOB, Permissions.SPAWN_MOB_STACK, Permissions.others(Permissions.SPAWN_MOB),
                Permissions.others(Permissions.FLY), Permissions.others(Permissions.gamemode(net.minecraft.world.level.GameType.CREATIVE)),
                Permissions.PREFIX + "audit.quarantine.acknowledge", Permissions.PREFIX + "dossier.notes.withdraw")));
    }

    @Test void actualCommandRootsAndCustomTagsAreSuggestedWithoutInventingAliases() {
        var names = PermissionSuggestions.names(List.of("help", "ftbquests", "/wand", "minecraft:seed"), List.of("vip", "custom_tag"));
        for (String root : List.of("help", "ftbquests", "/wand", "minecraft:seed")) assertTrue(names.contains(CommandGate.node(root)));
        assertTrue(names.contains(Permissions.tag("custom_tag")));
        assertTrue(names.contains(Permissions.tag("vip")));
        assertFalse(names.contains(CommandGate.node("seed")));
        assertFalse(names.contains(CommandGate.node("wand")));
    }

    @Test void registrationNeverGrantsAccessAndDoesNotDuplicateExistingNodes() {
        var event = new PermissionGatherEvent.Nodes();
        PermissionSuggestions.gather(event, List.of("help", "help"), List.of("vip", "vip"));
        int count = event.getNodes().size();
        PermissionSuggestions.gather(event, List.of("help"), List.of("vip"));
        assertEquals(count, event.getNodes().size());
        for (var node : event.getNodes()) {
            assertEquals(PermissionTypes.BOOLEAN, node.getType());
            assertEquals(false, node.getDefaultResolver().resolve(null, UUID.randomUUID()));
        }
    }

    @Test void discoveredModBundlesAreSuggestedWithFalseDefaults() {
        var event=new PermissionGatherEvent.Nodes();
        PermissionSuggestions.gather(event,List.of("/set","undo"),List.of(),
                List.of("worldedit","minecraft","crimeserveressentials","worldedit"));
        var names=event.getNodes().stream().map(node->node.getNodeName()).collect(Collectors.toSet());
        for(String id:List.of("worldedit","minecraft","crimeserveressentials")) {
            assertTrue(names.contains(CommandGate.modNode(id)));
            var node=event.getNodes().stream().filter(entry->entry.getNodeName().equals(CommandGate.modNode(id))).findFirst().orElseThrow();
            assertEquals(false,node.getDefaultResolver().resolve(null,UUID.randomUUID()));
        }
        assertEquals(names.size(),event.getNodes().size());
    }
}
