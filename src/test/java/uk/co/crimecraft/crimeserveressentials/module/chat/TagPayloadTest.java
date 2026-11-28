package uk.co.crimecraft.crimeserveressentials.module.chat;

import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.module.chat.network.TagActionPayload;
import uk.co.crimecraft.crimeserveressentials.module.chat.network.TagSnapshotPayload;
import static org.junit.jupiter.api.Assertions.*;

class TagPayloadTest {
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }

    @Test void snapshotRoundTripKeepsLabelsPermissionsAndPreview() {
        var payload = new TagSnapshotPayload(UUID.randomUUID(), true, true, true, "vip", 0, 1, "vip",
                Component.literal("[Admin] [VIP] [Alias] Hello"),
                List.of(new TagSnapshotPayload.Card("vip", Component.literal("[VIP]"), "Description", "minecraft:gold_ingot", true)), "Tag selected.");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            TagSnapshotPayload.CODEC.encode(buffer, payload);
            assertEquals(payload, TagSnapshotPayload.CODEC.decode(buffer));
        } finally { buffer.release(); }
    }

    @Test void actionCodecBoundsUntrustedStrings() {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            var valid = new TagActionPayload(UUID.randomUUID(), "query", "VIP", 0);
            TagActionPayload.CODEC.encode(buffer, valid);
            assertEquals(valid, TagActionPayload.CODEC.decode(buffer));
            assertThrows(RuntimeException.class, () -> TagActionPayload.CODEC.encode(buffer, new TagActionPayload(UUID.randomUUID(), "query", "x".repeat(51), 0)));
        } finally { buffer.release(); }
    }

    @Test void decoderRejectsForgedOversizedActionAndValue() {
        for (boolean oversizedAction : new boolean[]{true, false}) {
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            try {
                buffer.writeUUID(UUID.randomUUID());
                buffer.writeUtf(oversizedAction ? "x".repeat(17) : "query");
                buffer.writeUtf(oversizedAction ? "" : "x".repeat(51));
                buffer.writeVarInt(0);
                assertThrows(RuntimeException.class, () -> TagActionPayload.CODEC.decode(buffer));
            } finally { buffer.release(); }
        }
    }
}
