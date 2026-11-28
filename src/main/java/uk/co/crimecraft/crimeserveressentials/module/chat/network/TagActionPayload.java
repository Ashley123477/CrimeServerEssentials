package uk.co.crimecraft.crimeserveressentials.module.chat.network;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import uk.co.crimecraft.crimeserveressentials.CrimeServerEssentials;

public record TagActionPayload(UUID session, String action, String value, int page) implements CustomPacketPayload {
    public static final Type<TagActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CrimeServerEssentials.MOD_ID, "tag_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TagActionPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeUUID(payload.session());
                buffer.writeUtf(payload.action(), 16);
                buffer.writeUtf(payload.value(), 50);
                buffer.writeVarInt(payload.page());
            }, buffer -> new TagActionPayload(buffer.readUUID(), buffer.readUtf(16), buffer.readUtf(50), buffer.readVarInt()));

    @Override public Type<TagActionPayload> type() { return TYPE; }
}
