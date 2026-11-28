package uk.co.crimecraft.crimeserveressentials.mixin;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
@Mixin(ServerPlayer.class)
public abstract class HiddenDeathMixin {
    @Redirect(method="die",at=@At(value="INVOKE",target="Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void cse$quiet(PlayerList players,Component message,boolean overlay){if(!PlayerState.vanished(((ServerPlayer)(Object)this).getUUID()))players.broadcastSystemMessage(message,overlay);}
    @Redirect(method="die",at=@At(value="INVOKE",target="Lnet/minecraft/server/players/PlayerList;broadcastSystemToTeam(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/network/chat/Component;)V"))
    private void cse$quietTeam(PlayerList players,net.minecraft.world.entity.player.Player player,Component message){if(!PlayerState.vanished(player.getUUID()))players.broadcastSystemToTeam(player,message);}
    @Redirect(method="die",at=@At(value="INVOKE",target="Lnet/minecraft/server/players/PlayerList;broadcastSystemToAllExceptTeam(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/network/chat/Component;)V"))
    private void cse$quietOthers(PlayerList players,net.minecraft.world.entity.player.Player player,Component message){if(!PlayerState.vanished(player.getUUID()))players.broadcastSystemToAllExceptTeam(player,message);}
}
