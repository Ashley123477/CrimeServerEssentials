package uk.co.crimecraft.crimeserveressentials.mixin;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.module.chat.CommunicationCommands;
@Mixin(ServerPlayer.class)
public abstract class ChatDeliveryMixin {
    @Inject(method="sendChatMessage",at=@At("HEAD"),cancellable=true)
    private void cse$filter(OutgoingChatMessage message,boolean filtered,ChatType.Bound type,CallbackInfo ci){
        if(!(message instanceof OutgoingChatMessage.Player signed))return;
        var viewer=(ServerPlayer)(Object)this;var sender=viewer.getServer().getPlayerList().getPlayer(signed.message().sender());
        if(!CommunicationCommands.deliverPublic(viewer,sender))ci.cancel();
    }
}
