package uk.co.crimecraft.crimeserveressentials.mixin;
import net.minecraft.world.entity.*;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
@Mixin(Mob.class)
public abstract class HiddenTargetMixin {
    @ModifyVariable(method="setTarget",at=@At("HEAD"),argsOnly=true)
    private LivingEntity cse$untargetable(LivingEntity target){return target instanceof ServerPlayer p&&PlayerState.vanished(p.getUUID())?null:target;}
}
