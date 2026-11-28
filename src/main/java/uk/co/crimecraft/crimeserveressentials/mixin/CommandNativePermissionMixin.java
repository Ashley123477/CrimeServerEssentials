package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.nodes.PermissionDynamicContext;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uk.co.crimecraft.crimeserveressentials.permission.CommandGate;

@Mixin(value = PermissionAPI.class, remap = false)
public abstract class CommandNativePermissionMixin {
    @Inject(method = "getPermission", at = @At("HEAD"), cancellable = true)
    private static <T> void cse$commandAuthority(ServerPlayer player, PermissionNode<T> node,
            PermissionDynamicContext<?>[] context, CallbackInfoReturnable<T> result) {
        if (node.getType() == PermissionTypes.BOOLEAN && CommandGate.authorizesPermission(player, node.getNodeName())) {
            @SuppressWarnings("unchecked") T allowed = (T) Boolean.TRUE;
            result.setReturnValue(allowed);
        }
    }
}
