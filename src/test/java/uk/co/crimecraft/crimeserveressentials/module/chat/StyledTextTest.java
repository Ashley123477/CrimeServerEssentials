package uk.co.crimecraft.crimeserveressentials.module.chat;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StyledTextTest {
    private List<Style> styles(String text, boolean colors, boolean formats) {
        var result = new ArrayList<Style>();
        StyledText.parse(text, colors, formats).visit((style, segment) -> {
            if (!segment.isEmpty()) result.add(style);
            return java.util.Optional.empty();
        }, Style.EMPTY);
        return result;
    }

    @Test void noPermissionRemovesLegacyHexAndRawSectionStyles() {
        String text = "&cRed &#00ff00Green &x&1&2&3&4&5&6Hex \u00a7lBold";
        assertEquals("Red Green Hex Bold", StyledText.parse(text, false, false).getString());
        styles(text, false, false).forEach(style -> {
            assertNull(style.getColor());
            assertFalse(style.isBold());
        });
    }

    @Test void colorsAndFormatsRequireIndependentPermissions() {
        var colorOnly = styles("&c&lHello", true, false).getFirst();
        assertEquals(ChatFormatting.RED.getColor(), colorOnly.getColor().getValue());
        assertFalse(colorOnly.isBold());
        var formatOnly = styles("&c&lHello", false, true).getFirst();
        assertNull(formatOnly.getColor());
        assertTrue(formatOnly.isBold());
    }

    @Test void supportsHexResetAndDoesNotBleedStyles() {
        var styles = styles("&#123abcFirst&rSecond", true, true);
        assertEquals(0x123abc, styles.get(0).getColor().getValue());
        assertNull(styles.get(1).getColor());
        assertFalse(styles.get(1).isBold());
    }

    @Test void userTextNeverCreatesInteractiveActions() {
        String text = "<click:run_command:/op me>test</click>";
        assertEquals(text, StyledText.parse(text, true, true).getString());
        styles(text, true, true).forEach(style -> { assertNull(style.getClickEvent()); assertNull(style.getHoverEvent()); });
    }

    @Test void malformedCodesStayReadableAndControlsCannotInjectLines() {
        assertEquals("A &#zzzzzzB &qC D", StyledText.plain("A &#zzzzzzB &qC \nD"));
    }
}
