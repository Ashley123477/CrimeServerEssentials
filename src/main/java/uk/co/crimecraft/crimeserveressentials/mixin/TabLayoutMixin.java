package uk.co.crimecraft.crimeserveressentials.mixin;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.world.scores.*;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.client.TabNameLayout;

/** Budget follows vanilla columns, heads, objective space and ping reservation. */
@Mixin(PlayerTabOverlay.class)
public abstract class TabLayoutMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private List<PlayerInfo> getPlayerInfos(){throw new AssertionError();}
    @Shadow public abstract Component getNameForDisplay(PlayerInfo player);
    @Unique private List<PlayerInfo> cse$entries=List.of();
    @Unique private int cse$row,cse$budget;
    @Inject(method="render",at=@At("HEAD"))
    private void cse$layout(GuiGraphics graphics,int width,Scoreboard scoreboard,Objective objective,CallbackInfo ci) {
        cse$entries=getPlayerInfos();cse$row=0;
        int columns=Math.max(1,(cse$entries.size()+19)/20),scoreWidth=0;
        if(objective!=null) {
            if(objective.getRenderType()==ObjectiveCriteria.RenderType.HEARTS)scoreWidth=90;
            else for(var player:cse$entries) {
                var score=scoreboard.getPlayerScoreInfo(ScoreHolder.fromGameProfile(player.getProfile()),objective);
                var value=ReadOnlyScoreInfo.safeFormatValue(score,objective.numberFormatOrDefault(StyledFormat.PLAYER_LIST_DEFAULT));
                int pixels=minecraft.font.width(value);if(pixels>0)scoreWidth=Math.max(scoreWidth,minecraft.font.width(" ")+pixels);
            }
        }
        boolean heads=minecraft.isLocalServer()||minecraft.getConnection().getConnection().isEncrypted();
        cse$budget=TabNameLayout.textBudget(width,columns,heads,scoreWidth);
    }
    @Redirect(method="render",at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/components/PlayerTabOverlay;getNameForDisplay(Lnet/minecraft/client/multiplayer/PlayerInfo;)Lnet/minecraft/network/chat/Component;"))
    private Component cse$measureName(PlayerTabOverlay overlay,PlayerInfo player) {
        return TabNameLayout.fit(getNameForDisplay(player),player.getProfile().getName(),cse$budget,minecraft.font::width);
    }
    @Redirect(method="render",at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/Font;width(Lnet/minecraft/network/chat/FormattedText;)I",ordinal=0))
    private int cse$nameWidth(Font font,net.minecraft.network.chat.FormattedText name){return Math.min(cse$budget,font.width(name));}
    @Redirect(method="render",at=@At(value="INVOKE",target="Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)I"))
    private int cse$drawName(GuiGraphics graphics,Font font,Component name,int x,int y,int color) {
        String account=cse$row<cse$entries.size()?cse$entries.get(cse$row++).getProfile().getName():"";
        var fitted=TabNameLayout.fit(name,account,cse$budget,font::width);
        int pixels=font.width(fitted);
        if(pixels<=cse$budget)return graphics.drawString(font,fitted,x,y,color);
        // Extremely narrow columns: keep the full account name and scale that row.
        graphics.pose().pushPose();graphics.pose().translate(x,y,0);
        float scale=(float)cse$budget/pixels;graphics.pose().scale(scale,scale,1);
        int result=graphics.drawString(font,fitted,0,0,color);graphics.pose().popPose();return result;
    }
}
