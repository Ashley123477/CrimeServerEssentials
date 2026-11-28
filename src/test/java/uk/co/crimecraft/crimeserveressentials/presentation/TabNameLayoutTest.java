package uk.co.crimecraft.crimeserveressentials.presentation;
import net.minecraft.network.chat.*;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.client.TabNameLayout;
import static org.junit.jupiter.api.Assertions.*;
class TabNameLayoutTest {
    private int width(Component value){return value.getString().codePointCount(0,value.getString().length())*6;}
    @Test void longDecorationsPreserveAccountAndFitColumn() {
        var value=Component.literal("[Connected] [Criminal] Ashley1");
        var result=TabNameLayout.fit(value,"Ashley1",110,this::width);
        assertTrue(width(result)<=110);assertTrue(result.getString().endsWith("Ashley1"));assertTrue(result.getString().contains("…"));
    }
    @Test void narrowColumnsKeepFullAccountForScaledRendering() {
        var value=Component.literal("[Untouchable] LongAccountName16");
        assertEquals("LongAccountName16",TabNameLayout.fit(value,"LongAccountName16",20,this::width).getString());
    }
    @Test void stylesAndUnicodeRemainIntactAndShortNamesAreUntouched() {
        var value=Component.empty().append(Component.literal("[😀LongRank] ").withStyle(s->s.withColor(0x00b88c).withBold(true)))
                .append(Component.literal("Ashley1").withStyle(s->s.withColor(0xf4f8f7)));
        assertSame(value,TabNameLayout.fit(value,"Ashley1",500,this::width));
        var fitted=TabNameLayout.fit(value,"Ashley1",90,this::width);
        assertTrue(fitted.getString().contains("😀"));assertTrue(width(fitted)<=90);
        fitted.visit((style,text)->{if(text.equals("A"))assertEquals(0xf4f8f7,style.getColor().getValue());return java.util.Optional.empty();},Style.EMPTY);
    }
    @Test void budgetsReserveHeadsPingScoresAndAdditionalColumns() {
        assertEquals(428,TabNameLayout.textBudget(500,1,true,0));
        assertEquals(113,TabNameLayout.textBudget(500,2,true,90));
        assertEquals(1,TabNameLayout.textBudget(80,4,true,90));
    }
    @Test void thirdPartyNamesWithoutAccountSuffixAreStillBounded() {
        var fitted=TabNameLayout.fit(Component.literal("Very long custom display text"),"Ashley1",48,this::width);
        assertTrue(width(fitted)<=48);assertTrue(fitted.getString().endsWith("…"));
    }
}
