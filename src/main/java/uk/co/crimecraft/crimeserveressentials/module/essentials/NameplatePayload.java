package uk.co.crimecraft.crimeserveressentials.module.essentials;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import uk.co.crimecraft.crimeserveressentials.CrimeServerEssentials;

/** Clientbound only; a client can never submit a prefix or AFK status. */
public record NameplatePayload(UUID player, String prefix, boolean afk) implements CustomPacketPayload {
    public static final Type<NameplatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CrimeServerEssentials.MOD_ID, "nameplate"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NameplatePayload> CODEC = StreamCodec.of(
            (buffer, payload) -> { buffer.writeUUID(payload.player()); buffer.writeUtf(payload.prefix(), 256); buffer.writeBoolean(payload.afk()); },
            buffer -> new NameplatePayload(buffer.readUUID(), buffer.readUtf(256), buffer.readBoolean()));
    @Override public Type<NameplatePayload> type() { return TYPE; }
    public static void register(IEventBus bus, IPayloadHandler<NameplatePayload> handler) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").optional().playToClient(TYPE, CODEC, handler));
    }
}
