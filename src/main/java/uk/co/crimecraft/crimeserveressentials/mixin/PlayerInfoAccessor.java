package uk.co.crimecraft.crimeserveressentials.mixin;
import java.util.List;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.gen.Accessor;
@Mixin(ClientboundPlayerInfoUpdatePacket.class)
public interface PlayerInfoAccessor {
    @Mutable @Accessor("entries") void cse$entries(List<ClientboundPlayerInfoUpdatePacket.Entry> entries);
}
