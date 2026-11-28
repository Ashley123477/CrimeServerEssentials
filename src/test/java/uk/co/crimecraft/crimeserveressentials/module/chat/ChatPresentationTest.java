package uk.co.crimecraft.crimeserveressentials.module.chat;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChatPresentationTest {
    @Test void acceptsExactFormattingConversionWithEachPermissionCombination() {
        for (boolean color : new boolean[] {false, true}) {
            for (boolean format : new boolean[] {false, true}) {
                assertTrue(ChatPresentation.formattingOnly("&4&lHello", StyledText.parse("&4&lHello", color, format)));
                assertTrue(ChatPresentation.formattingOnly("&#ff8800Hello", StyledText.parse("&#ff8800Hello", color, format)));
            }
        }
    }
    @Test void substantiveTextChangesAndUnexpectedStyleRemainFlagged() {
        assertFalse(ChatPresentation.formattingOnly("&4&lHello", Component.literal("Different message")));
        assertFalse(ChatPresentation.formattingOnly("&4&lHello", Component.literal("Hello").withStyle(
                style -> style.withFont(ResourceLocation.fromNamespaceAndPath("othermod", "font")))));
        assertFalse(ChatPresentation.formattingOnly("&4&lHello", null));
    }
}
