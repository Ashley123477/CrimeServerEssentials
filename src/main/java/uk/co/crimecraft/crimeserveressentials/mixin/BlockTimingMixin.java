package uk.co.crimecraft.crimeserveressentials.mixin;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.module.utility.Diagnostics;
@Mixin(targets="net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
public abstract class BlockTimingMixin{
    @Shadow @Final private BlockEntity blockEntity;
    @Unique private long cse$started;
    @Inject(method="tick",at=@At("HEAD"))private void cse$start(CallbackInfo ci){cse$started=Diagnostics.start();}
    @Inject(method="tick",at=@At("RETURN"))private void cse$end(CallbackInfo ci){Diagnostics.block(blockEntity,cse$started);}
}
