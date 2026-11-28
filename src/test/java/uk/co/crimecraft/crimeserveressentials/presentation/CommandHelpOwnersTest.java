package uk.co.crimecraft.crimeserveressentials.presentation;

import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CommandHelpOwnersTest {
    @Test void lambdaCallbacksAndRequirementsUseOwningPackageWithoutCommandNameGuesses() {
        var topic=new CommandHelpOwners.Topic("worldedit","WorldEdit");
        var owners=new CommandHelpOwners(Map.of(getClass().getPackageName(),topic));
        assertEquals(topic,owners.owner(Commands.literal("/set").executes(c->1).build()));
        assertEquals(topic,owners.owner(Commands.literal("oddlyNamedRoot").requires(source->true).build()));
    }
    @Test void vanillaClassesAndUnknownLibrariesHaveDistinctOwnership() {
        var owners=new CommandHelpOwners(Map.of());
        assertEquals(CommandHelpOwners.MINECRAFT,owners.owner(CommandSourceStack.class));
        assertNull(owners.owner(String.class));
        assertNull(owners.owner(Commands.literal("unknown").build()));
    }
}
