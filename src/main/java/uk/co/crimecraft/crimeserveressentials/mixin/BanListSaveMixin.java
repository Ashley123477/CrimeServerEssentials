package uk.co.crimecraft.crimeserveressentials.mixin;

import java.io.IOException;
import net.minecraft.server.players.StoredUserList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.module.utility.BanListEdits;

@Mixin(StoredUserList.class)
public abstract class BanListSaveMixin {
    @Inject(method = "save", at = @At("HEAD"), cancellable = true)
    private void cse$saveBanEdit(CallbackInfo callback) throws IOException {
        if (BanListEdits.save((StoredUserList<?, ?>)(Object)this)) callback.cancel();
    }
}
