package uk.co.crimecraft.crimeserveressentials.mixin;

import java.util.Comparator;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import uk.co.crimecraft.crimeserveressentials.client.TabPriorities;

/** Sort before vanilla's 80-entry limit without modifying scoreboard team membership. */
@Mixin(PlayerTabOverlay.class)
public abstract class TabPriorityMixin {
    @ModifyArg(method="getPlayerInfos",at=@At(value="INVOKE",target="Ljava/util/stream/Stream;sorted(Ljava/util/Comparator;)Ljava/util/stream/Stream;"),index=0)
    private Comparator<PlayerInfo> cse$priority(Comparator<PlayerInfo> vanilla){return TabPriorities.comparator(vanilla);}
}
