package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.licence.LicenceHooks;

/** Opt-in whole-machine rules for machines using vanilla block-entity tick scheduling. */
@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
public abstract class MachineLicenceMixin {
    @Shadow @Final private BlockEntity blockEntity;
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void cse$licence(CallbackInfo ci) { if (!LicenceHooks.blockTick(blockEntity)) ci.cancel(); }
}
