package uk.co.crimecraft.crimeserveressentials.mixin;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
@Mixin(PlayerList.class)
public abstract class HiddenJoinMixin {
    @Inject(method="placeNewPlayer",at=@At("HEAD"))
    private void cse$joining(Connection connection,ServerPlayer player,CommonListenerCookie cookie,CallbackInfo ci){PlayerState.joining(player);}
    @Redirect(method="placeNewPlayer",at=@At(value="INVOKE",target="Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void cse$announcement(PlayerList players,Component message,boolean overlay,Connection connection,ServerPlayer player,CommonListenerCookie cookie){PlayerState.joining(player);if(!PlayerState.vanished(player.getUUID()))players.broadcastSystemMessage(message,overlay);}
}
