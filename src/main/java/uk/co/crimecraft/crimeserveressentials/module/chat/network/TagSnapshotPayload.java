package uk.co.crimecraft.crimeserveressentials.module.chat.network;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import uk.co.crimecraft.crimeserveressentials.CrimeServerEssentials;

public record TagSnapshotPayload(UUID session, boolean open, boolean allowed, boolean canSearch, String query,
                                 int page, int total, String selected, Component preview, List<Card> cards, String feedback) implements CustomPacketPayload {
    public static final int PAGE_SIZE = 9;
    public static final Type<TagSnapshotPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CrimeServerEssentials.MOD_ID, "tag_snapshot"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TagSnapshotPayload> CODEC = StreamCodec.of(
            (buffer, payload) -> {
                buffer.writeUUID(payload.session());
                buffer.writeBoolean(payload.open());
                buffer.writeBoolean(payload.allowed());
                buffer.writeBoolean(payload.canSearch());
                buffer.writeUtf(payload.query(), 50);
                buffer.writeVarInt(payload.page());
                buffer.writeVarInt(payload.total());
                buffer.writeUtf(payload.selected(), 48);
                ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buffer, payload.preview());
                if (payload.cards().size() > PAGE_SIZE) throw new IllegalArgumentException("Too many tag cards");
                buffer.writeVarInt(payload.cards().size());
                for (var card : payload.cards()) {
                    buffer.writeUtf(card.id(), 48);
                    ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buffer, card.label());
                    buffer.writeUtf(card.description(), 256);
                    buffer.writeUtf(card.icon(), 256);
                    buffer.writeBoolean(card.unlocked());
                }
                buffer.writeUtf(payload.feedback(), 256);
            }, buffer -> {
                UUID session = buffer.readUUID();
                boolean open = buffer.readBoolean(), allowed = buffer.readBoolean(), search = buffer.readBoolean();
                String query = buffer.readUtf(50);
                int page = buffer.readVarInt(), total = buffer.readVarInt();
                if (page < 0 || total < 0 || total > 1000) throw new IllegalArgumentException("Invalid tag page");
                String selected = buffer.readUtf(48);
                Component preview = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buffer);
                int count = buffer.readVarInt();
                if (count < 0 || count > PAGE_SIZE) throw new IllegalArgumentException("Invalid tag card count");
                var cards = new ArrayList<Card>();
                for (int i = 0; i < count; i++) cards.add(new Card(buffer.readUtf(48), ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buffer),
                        buffer.readUtf(256), buffer.readUtf(256), buffer.readBoolean()));
                return new TagSnapshotPayload(session, open, allowed, search, query, page, total, selected, preview, List.copyOf(cards), buffer.readUtf(256));
            });

    public record Card(String id, Component label, String description, String icon, boolean unlocked) {}
    @Override public Type<TagSnapshotPayload> type() { return TYPE; }
}
