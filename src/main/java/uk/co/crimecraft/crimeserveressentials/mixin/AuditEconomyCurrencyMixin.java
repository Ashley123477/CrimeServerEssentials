package uk.co.crimecraft.crimeserveressentials.mixin;

import org.spongepowered.asm.mixin.*;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import uk.co.crimecraft.crimeserveressentials.module.audit.*;

@Pseudo
@Mixin(targets={"com.ashley.ceconomy.api.currency.inventory.ItemCurrencyInventory",
        "com.ashley.ceconomy.api.currency.inventory.BlockCurrencyInventory",
        "com.ashley.ceconomy.api.currency.inventory.EnderCurrencyInventory"},remap=false)
public abstract class AuditEconomyCurrencyMixin {
    @WrapMethod(method="setCurrency",remap=false)
    private void crimeserveressentials$currency(long amount,Operation<Void> original) {
        var audit=AuditService.active();
        if(audit==null || !audit.server().isSameThread()) { original.call(amount); return; }
        long before;
        try { before=EconomyAudit.balance(this); }
        catch(Exception failure) { audit.captureFailure(failure); original.call(amount); return; }
        try { original.call(amount); }
        finally { EconomyAudit.changed(this,before); }
    }
}
