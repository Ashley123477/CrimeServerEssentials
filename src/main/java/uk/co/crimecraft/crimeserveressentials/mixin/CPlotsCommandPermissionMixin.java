package uk.co.crimecraft.crimeserveressentials.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import uk.co.crimecraft.crimeserveressentials.permission.CommandGate;

/** Command grants do not change CPlots' in-world packet, block or team protections. */
@Pseudo
@Mixin(targets={"com.ashley.cplots.command.CPlotsCommandBase", "com.ashley.cplots.command.PlotCommands"}, remap=false)
public abstract class CPlotsCommandPermissionMixin {
    @WrapOperation(method="*", at=@At(value="INVOKE",
            target="Lcom/ashley/cplots/packet/PacketAccess;isAdministrator(Lnet/minecraft/world/entity/player/Player;)Z"), remap=false)
    private static boolean cse$commandAdministrator(Player player, Operation<Boolean> original) {
        return player instanceof ServerPlayer serverPlayer && CommandGate.authorizesCommand(serverPlayer, "cplots")
                || original.call(player);
    }
}
