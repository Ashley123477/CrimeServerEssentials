package uk.co.crimecraft.crimeserveressentials.mixin;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class FreezeMixin {
    @Shadow public ServerPlayer player;
    @Inject(method={"handleMovePlayer","handleMoveVehicle","handlePlayerInput","handlePlayerAction","handleUseItem","handleUseItemOn","handleInteract","handleContainerClick","handleContainerButtonClick","handlePlaceRecipe"},at=@At("HEAD"),cancellable=true)
    private void cse$freeze(CallbackInfo ci){
        // Actions reach the server thread through their normal packet dispatch; freeze state is server-only.
        if(player.getServer().isSameThread()&&(PlayerState.frozen(player)||uk.co.crimecraft.crimeserveressentials.module.disclaimer.DisclaimerModule.blocked(player)))ci.cancel();
    }
    @Inject(method={"handlePlayerAction","handleUseItem","handleUseItemOn","handleInteract"},at=@At("HEAD"),cancellable=true)
    private void cse$observeOnly(CallbackInfo ci){if(player.getServer().isSameThread()&&PlayerState.vanished(player.getUUID()))ci.cancel();}
    @Inject(method={"handleSetCreativeModeSlot","handleSetCarriedItem","handleEditBook","handleSignUpdate","handleSelectTrade","handleRenameItem","handlePickItem"},at=@At("HEAD"),cancellable=true)
    private void cse$disclaimer(CallbackInfo ci){if(player.getServer().isSameThread()&&(PlayerState.frozen(player)||uk.co.crimecraft.crimeserveressentials.module.disclaimer.DisclaimerModule.blocked(player)))ci.cancel();}
}
