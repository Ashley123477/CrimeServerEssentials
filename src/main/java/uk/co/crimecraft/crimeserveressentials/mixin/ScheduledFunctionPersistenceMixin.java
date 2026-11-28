package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.timers.TimerCallback;
import net.minecraft.world.level.timers.TimerCallbacks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uk.co.crimecraft.crimeserveressentials.permission.ScheduledCommandActor;

@Mixin(TimerCallbacks.class)
public abstract class ScheduledFunctionPersistenceMixin<C> {
    @Inject(method = "serialize", at = @At("RETURN"))
    private void cse$saveActor(TimerCallback<C> callback, CallbackInfoReturnable<CompoundTag> result) {
        ScheduledCommandActor.save(callback, result.getReturnValue());
    }

    @Inject(method = "deserialize", at = @At("RETURN"))
    private void cse$loadActor(CompoundTag tag, CallbackInfoReturnable<TimerCallback<C>> result) {
        ScheduledCommandActor.load(result.getReturnValue(), tag);
    }
}
