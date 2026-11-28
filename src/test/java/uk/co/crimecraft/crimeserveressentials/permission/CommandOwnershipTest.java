package uk.co.crimecraft.crimeserveressentials.permission;

import com.mojang.brigadier.CommandDispatcher;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.permission.fixtures.OtherModCommand;
import static org.junit.jupiter.api.Assertions.*;

class CommandOwnershipTest {
    private final CommandOwnership owners=new CommandOwnership(Map.of(
            getClass().getPackageName(),new CommandOwnership.Owner("worldedit","WorldEdit"),
            OtherModCommand.class.getPackageName(),new CommandOwnership.Owner("anothermod","Another mod")));

    @Test void unrelatedRootSpellingsUseCodeOwnershipIncludingSlashNamesAndAliases() {
        for(String root:java.util.List.of("/set","/wand","undo","worldedit:set","unexpectedAlias"))
            assertEquals("worldedit",owners.rootOwner(Commands.literal(root).executes(c->1).build()));
    }

    @Test void commandlessParentAndRedirectAliasesUseTheirExecutableBranches() {
        var dispatcher=new CommandDispatcher<CommandSourceStack>();
        var root=dispatcher.register(Commands.literal("worldedit").then(Commands.literal("help").executes(c->1)));
        var alias=dispatcher.register(Commands.literal("we").redirect(root));
        assertEquals("worldedit",owners.rootOwner(root));
        assertEquals("worldedit",owners.rootOwner(alias));
    }

    @Test void sharedRootsAndLateForeignBranchesAreNotBundled() {
        var root=Commands.literal("shared").then(Commands.literal("first").executes(c->1)).build();
        assertEquals("worldedit",owners.rootOwner(root));
        root.addChild(Commands.literal("second").executes(new OtherModCommand()).build());
        assertNull(owners.rootOwner(root));
    }

    @Test void unknownCallbacksCannotBeClaimedThroughAnUnrelatedKnownBranch() {
        var root=Commands.literal("shared").executes(new OtherModCommand()).build();
        var partial=new CommandOwnership(Map.of(getClass().getPackageName(),new CommandOwnership.Owner("worldedit","WorldEdit")));
        root.addChild(Commands.literal("known").executes(c->1).build());
        assertNull(partial.rootOwner(root));
        assertNull(partial.rootOwner(Commands.literal("worldedit:invented").build()));
        assertNull(partial.rootOwner(Commands.literal("claimed").requires(source->true).executes(new OtherModCommand()).build()));
    }

    @Test void redirectsBackToTheDispatcherDoNotClaimAllServerCommands() {
        var dispatcher=new CommandDispatcher<CommandSourceStack>();
        dispatcher.register(Commands.literal("foreign").executes(new OtherModCommand()));
        var root=dispatcher.register(Commands.literal("execute").executes(c->1)
                .then(Commands.literal("run").redirect(dispatcher.getRoot())));
        assertEquals("worldedit",owners.rootOwner(root));
    }

    @Test void unchangedTreesReuseOwnershipButDeepChangesAndRemovalsInvalidateIt() {
        var cached = org.mockito.Mockito.spy(owners);
        var leaf = Commands.literal("leaf").executes(c -> 1).build();
        var root = Commands.literal("root").then(Commands.literal("branch").then(leaf)).build();
        assertEquals("worldedit", cached.rootOwner(root));
        org.mockito.Mockito.clearInvocations(cached);
        assertEquals("worldedit", cached.rootOwner(root));
        org.mockito.Mockito.verify(cached, org.mockito.Mockito.never()).owner(org.mockito.ArgumentMatchers.any(Class.class));
        leaf.addChild(Commands.literal("foreign").executes(new OtherModCommand()).build());
        assertNull(cached.rootOwner(root));
        uk.co.crimecraft.crimeserveressentials.module.utility.CommandRoots.remove(leaf, "foreign");
        assertEquals("worldedit", cached.rootOwner(root));
    }

    @Test void replacementCallbacksAndRedirectTargetChangesInvalidateCachedOwners() {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        var root = dispatcher.register(Commands.literal("root").then(Commands.literal("leaf").executes(c -> 1)));
        var alias = dispatcher.register(Commands.literal("alias").redirect(root));
        assertEquals("worldedit", owners.rootOwner(alias));
        dispatcher.register(Commands.literal("root").then(Commands.literal("leaf").executes(new OtherModCommand())));
        assertEquals("anothermod", owners.rootOwner(alias));
        assertEquals("anothermod", owners.rootOwner(root));
    }
}
