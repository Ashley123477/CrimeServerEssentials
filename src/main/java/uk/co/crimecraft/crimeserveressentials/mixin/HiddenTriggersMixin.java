package uk.co.crimecraft.crimeserveressentials.mixin;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
@Mixin(Entity.class)
public abstract class HiddenTriggersMixin {
    @Inject(method="isIgnoringBlockTriggers",at=@At("HEAD"),cancellable=true)
    private void cse$noTriggers(CallbackInfoReturnable<Boolean> cir){if((Object)this instanceof ServerPlayer p&&PlayerState.vanished(p.getUUID()))cir.setReturnValue(true);}
    @Inject(method="gameEvent(Lnet/minecraft/core/Holder;Lnet/minecraft/world/entity/Entity;)V",at=@At("HEAD"),cancellable=true)
    private void cse$noVibrations(CallbackInfo ci){if((Object)this instanceof ServerPlayer p&&PlayerState.vanished(p.getUUID()))ci.cancel();}
}
