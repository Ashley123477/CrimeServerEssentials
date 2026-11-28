package uk.co.crimecraft.crimeserveressentials.mixin;
import java.util.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.network.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class HiddenPacketsMixin {
    @ModifyVariable(method="send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V",at=@At("HEAD"),argsOnly=true)
    private Packet<?> cse$filter(Packet<?> packet){
        if((Object)this instanceof ServerGamePacketListenerImpl listener&&packet instanceof ClientboundPlayerInfoUpdatePacket info){
            var entries=info.entries().stream().filter(entry->!PlayerState.hidden(entry.profileId(),listener.player.getUUID())).toList();
            if(entries.size()!=info.entries().size()) {var copy=new ClientboundPlayerInfoUpdatePacket(EnumSet.copyOf(info.actions()),List.of());((PlayerInfoAccessor)copy).cse$entries(entries);return copy;}
        }return packet;
    }
}
