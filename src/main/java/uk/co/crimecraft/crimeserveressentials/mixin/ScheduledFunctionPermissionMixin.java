package uk.co.crimecraft.crimeserveressentials.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.timers.FunctionCallback;
import net.minecraft.world.level.timers.FunctionTagCallback;
import net.minecraft.world.level.timers.TimerQueue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.permission.CommandGate;
import uk.co.crimecraft.crimeserveressentials.permission.ScheduledCommandActor;

@Mixin({FunctionCallback.class, FunctionTagCallback.class})
public abstract class ScheduledFunctionPermissionMixin implements ScheduledCommandActor {
    @Unique private UUID cse$actor;
    @Override public UUID cse$getActor() { return cse$actor; }
    @Override public void cse$setActor(UUID actor) { cse$actor = actor; }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void cse$rememberScheduler(CallbackInfo ci) { cse$actor = SCHEDULING.get(); }

    @WrapMethod(method = "handle(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/world/level/timers/TimerQueue;J)V")
    private void cse$restoreScheduler(MinecraftServer server, TimerQueue<MinecraftServer> queue,
            long time, Operation<Void> original) {
        if (cse$actor == null) original.call(server, queue, time);
        else CommandGate.asInitiator(cse$actor, () -> original.call(server, queue, time));
    }
}
