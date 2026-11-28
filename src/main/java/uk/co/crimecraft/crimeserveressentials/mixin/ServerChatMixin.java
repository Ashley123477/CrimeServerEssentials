package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.network.chat.ChatType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import uk.co.crimecraft.crimeserveressentials.module.chat.ChatModule;

/** Change only the presentation binding; vanilla retains signatures, filtering and delivery. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerChatMixin {
    @Shadow public ServerPlayer player;

    @ModifyArg(method = "broadcastChatMessage", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;broadcastChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/network/chat/ChatType$Bound;)V"), index = 2)
    private ChatType.Bound crimeserveressentials$chatType(ChatType.Bound original) {
        return ChatModule.bindChat(player, original);
    }
}
