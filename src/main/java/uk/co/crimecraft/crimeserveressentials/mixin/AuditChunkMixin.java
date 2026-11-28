package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.module.audit.AuditService;

@Mixin(LevelChunk.class)
public abstract class AuditChunkMixin {
    @Inject(method="setBlockEntity",at=@At("TAIL"))
    private void crimeserveressentials$baseline(BlockEntity entity,CallbackInfo ci) { AuditService.baseline(entity); }
}
