package uk.co.crimecraft.crimeserveressentials.module.utility;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import uk.co.crimecraft.crimeserveressentials.CrimeServerEssentials;

/** The abilities packet carries the speed; this packet identifies CSE's ownership of it. */
public record FlightSpeedPayload(boolean commanded) implements CustomPacketPayload {
    public static final Type<FlightSpeedPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CrimeServerEssentials.MOD_ID, "flight_speed"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FlightSpeedPayload> CODEC = StreamCodec.of(
            (buffer, value) -> buffer.writeBoolean(value.commanded()),
            buffer -> new FlightSpeedPayload(buffer.readBoolean()));

    @Override public Type<FlightSpeedPayload> type() { return TYPE; }

    public static void register(IEventBus bus, IPayloadHandler<FlightSpeedPayload> handler) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").optional().playToClient(TYPE, CODEC, handler));
    }
}
