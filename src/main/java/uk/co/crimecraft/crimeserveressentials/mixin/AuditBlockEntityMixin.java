package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.module.audit.AuditService;

@Mixin(BlockEntity.class)
public abstract class AuditBlockEntityMixin {
    @Inject(method="setChanged(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V",at=@At("HEAD"))
    private static void crimeserveressentials$dirty(net.minecraft.world.level.Level level,net.minecraft.core.BlockPos pos,
                                                   net.minecraft.world.level.block.state.BlockState state,CallbackInfo ci) {
        if(AuditService.tracking(level) && level.hasChunkAt(pos)) {
            var entity=level.getBlockEntity(pos); if(entity!=null) AuditService.dirty(entity);
        }
    }
}
