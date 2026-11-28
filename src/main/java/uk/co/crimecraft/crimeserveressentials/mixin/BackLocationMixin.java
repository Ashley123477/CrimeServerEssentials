package uk.co.crimecraft.crimeserveressentials.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.module.utility.BackService;

@Mixin(ServerPlayer.class)
public abstract class BackLocationMixin {
    @WrapMethod(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z")
    private boolean cse$rememberTeleport(ServerLevel level, double x, double y, double z, Set<RelativeMovement> relative, float yaw, float pitch, Operation<Boolean> original) {
        return BackService.trackTeleport((ServerPlayer)(Object)this, () -> original.call(level, x, y, z, relative, yaw, pitch));
    }

    @WrapMethod(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDFF)V")
    private void cse$rememberDimensionTeleport(ServerLevel level, double x, double y, double z, float yaw, float pitch, Operation<Void> original) {
        BackService.trackTeleport((ServerPlayer)(Object)this, () -> original.call(level, x, y, z, yaw, pitch));
    }

    @WrapMethod(method = "teleportTo(DDD)V")
    private void cse$rememberPositionTeleport(double x, double y, double z, Operation<Void> original) {
        BackService.trackTeleport((ServerPlayer)(Object)this, () -> original.call(x, y, z));
    }

    @WrapMethod(method = "teleportRelative")
    private void cse$rememberRelativeTeleport(double x, double y, double z, Operation<Void> original) {
        BackService.trackTeleport((ServerPlayer)(Object)this, () -> original.call(x, y, z));
    }

    // TAIL is the completed death path; NeoForge's cancelled-death early return is excluded.
    @Inject(method = "die", at = @At("TAIL"))
    private void cse$rememberDeath(DamageSource source, CallbackInfo ci) {
        BackService.rememberDeath((ServerPlayer)(Object)this);
    }
}
