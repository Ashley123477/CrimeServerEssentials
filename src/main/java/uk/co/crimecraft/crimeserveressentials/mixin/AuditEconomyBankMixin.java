package uk.co.crimecraft.crimeserveressentials.mixin;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uk.co.crimecraft.crimeserveressentials.module.audit.EconomyAudit;

@Pseudo
@Mixin(targets="com.ashley.ceconomy.block.entity.BankBlockEntity",remap=false)
public abstract class AuditEconomyBankMixin {
    @Inject(method="getCurrencyInventory",at=@At("RETURN"),remap=false)
    private void crimeserveressentials$bank(CallbackInfoReturnable<Object> result) {
        EconomyAudit.bind(result.getReturnValue(),(net.minecraft.world.level.block.entity.BlockEntity)(Object)this);
    }
}
