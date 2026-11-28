package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uk.co.crimecraft.crimeserveressentials.permission.CommandGate;

/** WorldEdit checks its actor/provider directly rather than NeoForge's permission API. */
@Pseudo
@Mixin(targets="com.sk89q.worldedit.neoforge.NeoForgePlayer",remap=false)
public abstract class WorldEditCommandPermissionMixin {
    @Shadow @Final private ServerPlayer player;

    @Inject(method="hasPermission",at=@At("HEAD"),cancellable=true,remap=false)
    private void cse$commandAuthority(String permission,CallbackInfoReturnable<Boolean> result) {
        if(CommandGate.authorizesPermission(player,permission)
                ||CommandGate.authorizesModPermission(player,"worldedit",permission))result.setReturnValue(true);
    }
}
