package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import uk.co.crimecraft.crimeserveressentials.module.utility.MovementState;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerMovementMixin {
    @Shadow public ServerPlayer player;

    @ModifyConstant(method = "handleMovePlayer", constant = @Constant(floatValue = 100.0F))
    private float crimeserveressentials$flightMovementThreshold(float vanilla) {
        return MovementState.flightMovementThreshold(player, vanilla);
    }
}
