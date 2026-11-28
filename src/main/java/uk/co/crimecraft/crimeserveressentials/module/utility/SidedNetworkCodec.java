package uk.co.crimecraft.crimeserveressentials.module.utility;

import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketFlow;

/** Marker implemented only by the optional oωo codec mixin. */
public interface SidedNetworkCodec {
    StreamCodec<?,?> cse$codec(PacketFlow flow);
}
