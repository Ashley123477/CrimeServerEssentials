package uk.co.crimecraft.crimeserveressentials.mixin;
import net.minecraft.world.entity.*;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
@Mixin(LivingEntity.class)
public abstract class HiddenPhysicsMixin {
    @Inject(method={"isPickable","isPushable"},at=@At("HEAD"),cancellable=true)
    private void cse$nonphysical(CallbackInfoReturnable<Boolean> cir){if((Object)this instanceof ServerPlayer p&&PlayerState.vanished(p.getUUID()))cir.setReturnValue(false);}
    @Inject(method="push(Lnet/minecraft/world/entity/Entity;)V",at=@At("HEAD"),cancellable=true)
    private void cse$noPush(Entity other,CallbackInfo ci){if((Object)this instanceof ServerPlayer p&&PlayerState.vanished(p.getUUID())||other instanceof ServerPlayer target&&PlayerState.vanished(target.getUUID()))ci.cancel();}
}
