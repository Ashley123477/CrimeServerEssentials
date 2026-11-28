package uk.co.crimecraft.crimeserveressentials.mixin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
@Mixin(Player.class)
public abstract class HiddenSoundsMixin {
    @Inject(method={"playSound","playStepSound","touch"},at=@At("HEAD"),cancellable=true)
    private void cse$quiet(CallbackInfo ci){if((Object)this instanceof ServerPlayer p&&(PlayerState.vanished(p.getUUID())||uk.co.crimecraft.crimeserveressentials.module.disclaimer.DisclaimerModule.blocked(p)))ci.cancel();}
}
