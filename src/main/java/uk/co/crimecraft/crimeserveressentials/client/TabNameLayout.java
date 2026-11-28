package uk.co.crimecraft.crimeserveressentials.client;

import java.util.ArrayList;
import java.util.Optional;
import java.util.function.ToIntFunction;
import net.minecraft.network.chat.*;

/** Fit decorations before the account name, retaining per-character formatting. */
public final class TabNameLayout {
    private TabNameLayout() {}
    public static Component fit(Component original, String account, int budget, ToIntFunction<Component> width) {
        if(width.applyAsInt(original)<=budget)return original;
        var glyphs=new ArrayList<Component>();
        original.visit((style,text)->{text.codePoints().forEach(cp->glyphs.add(Component.literal(new String(Character.toChars(cp))).withStyle(style)));return Optional.empty();},Style.EMPTY);
        boolean accountSuffix=original.getString().endsWith(account);
        int suffixSize=accountSuffix?account.codePointCount(0,account.length()):0;
        int split=glyphs.size()-suffixSize;
        var suffix=Component.empty();for(int i=split;i<glyphs.size();i++)suffix.append(glyphs.get(i));
        if(accountSuffix && width.applyAsInt(suffix)>=budget)return suffix;
        Component best=accountSuffix?suffix:Component.empty();var prefix=Component.empty();
        for(int keep=1;keep<split;keep++) {
            prefix.append(glyphs.get(keep-1));
            var result=prefix.copy().append(Component.literal("…").withStyle(glyphs.get(keep-1).getStyle()));
            if(accountSuffix)result.append(" ").append(suffix.copy());
            if(width.applyAsInt(result)>budget)break;
            best=result;
        }
        return best;
    }
    public static int textBudget(int screenWidth,int columns,boolean heads,int scoreWidth) {
        return Math.max(1,(screenWidth-50)/Math.max(1,columns)-(heads?9:0)-Math.max(0,scoreWidth)-13);
    }
}
