package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uk.co.crimecraft.crimeserveressentials.module.utility.SpawnMobBatch;

@Mixin(ServerLevel.class)
public abstract class SpawnMobBatchMixin {
    @Inject(method = "addEntity", at = @At("HEAD"), cancellable = true)
    private void cse$stageSpawn(Entity entity, CallbackInfoReturnable<Boolean> result) {
        if (SpawnMobBatch.defer((ServerLevel)(Object)this, entity)) result.setReturnValue(true);
    }
}
