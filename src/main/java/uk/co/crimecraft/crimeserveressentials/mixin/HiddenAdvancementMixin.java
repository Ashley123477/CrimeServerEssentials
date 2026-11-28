package uk.co.crimecraft.crimeserveressentials.mixin;
import net.minecraft.network.chat.Component;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
@Mixin(PlayerAdvancements.class)
public abstract class HiddenAdvancementMixin{
    @Shadow private ServerPlayer player;
    @Redirect(method="lambda$award$2",at=@At(value="INVOKE",target="Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private void cse$quiet(PlayerList players,Component message,boolean overlay){if(!PlayerState.vanished(player.getUUID()))players.broadcastSystemMessage(message,overlay);}
}
