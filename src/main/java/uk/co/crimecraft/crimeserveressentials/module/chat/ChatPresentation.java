package uk.co.crimecraft.crimeserveressentials.module.chat;

import net.minecraft.network.chat.Component;

/** Recognize exactly the mod's four permission-dependent legacy formatting conversions. */
public final class ChatPresentation {
    private ChatPresentation() {}
    public static boolean formattingOnly(String signedText, Component displayedBody) {
        if (displayedBody == null) return false;
        for (boolean color : new boolean[] {false, true}) {
            for (boolean format : new boolean[] {false, true}) {
                if (StyledText.parse(signedText, color, format).equals(displayedBody)) return true;
            }
        }
        return false;
    }
}
