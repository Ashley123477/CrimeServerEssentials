package uk.co.crimecraft.crimeserveressentials.mixin;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.Coerce;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import uk.co.crimecraft.crimeserveressentials.module.audit.AuditContext;

@Pseudo
@Mixin(targets="com.ashley.ceconomy.api.currency.CurrencyHelper",remap=false)
public abstract class AuditEconomyTransferMixin {
    @WrapMethod(method="tryTransferCurrency",remap=false)
    private static boolean crimeserveressentials$transfer(@Coerce Object from,@Coerce Object to,long amount,Operation<Boolean> original) {
        try(var scope=AuditContext.system("currency_transfer")) { return original.call(from,to,amount); }
    }
    @WrapMethod(method="transferOrFillCurrency",remap=false)
    private static void crimeserveressentials$fill(@Coerce Object from,@Coerce Object to,long amount,Operation<Void> original) {
        try(var scope=AuditContext.system("currency_transfer")) { original.call(from,to,amount); }
    }
}
