package uk.co.crimecraft.crimeserveressentials.module.chat;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/** Literal text only: no click actions, MiniMessage commands or user-supplied components. */
public final class StyledText {
    private StyledText() {}

    public static MutableComponent parse(String text, boolean colors, boolean formats) {
        var result = Component.empty();
        var segment = new StringBuilder();
        Style style = Style.EMPTY;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c == '&' || c == '\u00a7') && i + 1 < text.length()) {
                char code = Character.toLowerCase(text.charAt(i + 1));
                int length = 0;
                TextColor hex = null;
                if (code == '#' && i + 8 <= text.length() && text.substring(i + 2, i + 8).matches("[0-9a-fA-F]{6}")) {
                    hex = TextColor.fromRgb(Integer.parseInt(text.substring(i + 2, i + 8), 16));
                    length = 8;
                } else if (code == 'x' && i + 14 <= text.length()) {
                    var digits = new StringBuilder();
                    for (int n = 0; n < 6; n++) {
                        char marker = text.charAt(i + 2 + n * 2);
                        char digit = text.charAt(i + 3 + n * 2);
                        if ((marker != '&' && marker != '\u00a7') || Character.digit(digit, 16) < 0) break;
                        digits.append(digit);
                    }
                    if (digits.length() == 6) {
                        hex = TextColor.fromRgb(Integer.parseInt(digits.toString(), 16));
                        length = 14;
                    }
                }
                var formatting = ChatFormatting.getByCode(code);
                if (hex != null || formatting != null) {
                    if (!segment.isEmpty()) {
                        result.append(Component.literal(segment.toString()).setStyle(style));
                        segment.setLength(0);
                    }
                    if (hex != null) {
                        if (colors) style = Style.EMPTY.withColor(hex);
                    } else {
                        length = 2;
                        if (formatting == ChatFormatting.RESET) style = Style.EMPTY;
                        else if (formatting.isColor() && colors) style = Style.EMPTY.applyFormat(formatting);
                        else if (formatting.isFormat() && formats) style = style.applyFormat(formatting);
                    }
                    i += length - 1;
                    continue;
                }
            }
            // Prevent raw section signs, newlines and control characters bypassing the parser.
            if (c != '\u00a7' && !Character.isISOControl(c)) segment.append(c);
        }
        if (!segment.isEmpty()) result.append(Component.literal(segment.toString()).setStyle(style));
        return result;
    }

    public static String plain(String text) { return parse(text, false, false).getString(); }
}
