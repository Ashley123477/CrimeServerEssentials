package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import uk.co.crimecraft.crimeserveressentials.module.utility.SidedNetworkCodec;

@Pseudo
@Mixin(targets="io.wispforest.owo.network.neoforge.SidedPacketCodec",remap=false)
public abstract class OwoSidedPacketCodecMixin implements SidedNetworkCodec {
    @Shadow(remap=false) public abstract StreamCodec<?,?> getCodec(PacketFlow flow);
    @Override public StreamCodec<?,?> cse$codec(PacketFlow flow){return getCodec(flow);}
}
