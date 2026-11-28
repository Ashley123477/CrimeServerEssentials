package uk.co.crimecraft.crimeserveressentials.mixin;

import appeng.api.networking.IGridNode;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.blockentity.misc.InscriberBlockEntity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uk.co.crimecraft.crimeserveressentials.api.licence.LicenceApi;

/** Grid-driven processing bypasses ordinary block-entity ticks, so it needs this adapter. */
@Pseudo
@Mixin(targets = "appeng.blockentity.misc.InscriberBlockEntity", remap = false)
public abstract class InscriberLicenceMixin {
    @Inject(method = "tickingRequest", at = @At("HEAD"), cancellable = true, remap = false)
    private void cse$licence(IGridNode node, int elapsed, CallbackInfoReturnable<TickRateModulation> cir) {
        if (!LicenceApi.active(LicenceApi.INSCRIBER)) return;
        var machine = (InscriberBlockEntity)(Object)this;
        if (!uk.co.crimecraft.crimeserveressentials.licence.InscriberLicences.check(machine).allowed()) {
            // Covers progress, the smash/completion phase and energy consumption. Retry rather than sleep forever.
            cir.setReturnValue(TickRateModulation.SLOWER);
        }
    }
}
