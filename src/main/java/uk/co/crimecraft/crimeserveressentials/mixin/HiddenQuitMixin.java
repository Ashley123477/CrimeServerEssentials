package uk.co.crimecraft.crimeserveressentials.mixin;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class HiddenQuitMixin{
    @Shadow public ServerPlayer player;
    @Redirect(method="removePlayerFromWorld",at=@At(value="INVOKE",target="Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void cse$quiet(PlayerList players,Component message,boolean overlay){if(!PlayerState.vanished(player.getUUID()))players.broadcastSystemMessage(message,overlay);}
}
