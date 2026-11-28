package uk.co.crimecraft.crimeserveressentials.module.utility;

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FlightSpeedPayloadTest {
    @Test void commandAndReleaseRoundTrip() {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            for (boolean commanded : new boolean[]{true, false}) {
                var payload = new FlightSpeedPayload(commanded);
                FlightSpeedPayload.CODEC.encode(buffer, payload);
                assertEquals(payload, FlightSpeedPayload.CODEC.decode(buffer));
                assertEquals(0, buffer.readableBytes());
            }
        } finally { buffer.release(); }
    }
}
