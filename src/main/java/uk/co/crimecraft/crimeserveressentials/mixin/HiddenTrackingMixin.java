package uk.co.crimecraft.crimeserveressentials.mixin;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;

@Mixin(targets="net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class HiddenTrackingMixin {
    @Shadow @Final Entity entity;
    @Shadow public abstract void removePlayer(ServerPlayer player);
    @Inject(method="updatePlayer",at=@At("HEAD"),cancellable=true)
    private void cse$hide(ServerPlayer viewer,CallbackInfo ci){if(entity instanceof ServerPlayer target&&PlayerState.hiddenFrom(target,viewer)){removePlayer(viewer);ci.cancel();}}
}
