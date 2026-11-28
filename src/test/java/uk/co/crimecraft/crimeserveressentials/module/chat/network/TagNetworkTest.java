package uk.co.crimecraft.crimeserveressentials.module.chat.network;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TagNetworkTest {
    @Test void openingCooldownIsPerPlayerAndRejectedRequestsDoNotExtendIt() {
        UUID player = UUID.randomUUID();
        long now = 1_000_000_000L;
        assertTrue(TagNetwork.allowOpen(player, now));
        assertFalse(TagNetwork.allowOpen(player, now + 1));
        assertFalse(TagNetwork.allowOpen(player, now + 999_999_999L));
        assertTrue(TagNetwork.allowOpen(UUID.randomUUID(), now + 1));
        assertTrue(TagNetwork.allowOpen(player, now + 1_000_000_000L));
    }
}
