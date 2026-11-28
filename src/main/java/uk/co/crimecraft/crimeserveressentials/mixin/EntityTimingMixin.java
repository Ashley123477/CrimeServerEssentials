package uk.co.crimecraft.crimeserveressentials.mixin;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.module.utility.Diagnostics;
@Mixin(ServerLevel.class)
public abstract class EntityTimingMixin{
    @Unique private long cse$started;
    @Inject(method="tickNonPassenger",at=@At("HEAD"))private void cse$start(Entity entity,CallbackInfo ci){cse$started=Diagnostics.start();}
    @Inject(method="tickNonPassenger",at=@At("RETURN"))private void cse$end(Entity entity,CallbackInfo ci){Diagnostics.entity(entity,cse$started);}
}
