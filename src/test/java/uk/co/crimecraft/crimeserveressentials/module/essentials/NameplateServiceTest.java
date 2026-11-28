package uk.co.crimecraft.crimeserveressentials.module.essentials;

import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.module.afk.ManualAfkService;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NameplateServiceTest {
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @Test void prefixRequiresPermissionAndIsBoundedWithAfkIndependentOfChatModule() {
        var player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(UUID.randomUUID());
        var permissions = mock(PermissionService.class);
        var afk = mock(ManualAfkService.class);
        when(afk.isAway(player)).thenReturn(true);
        when(permissions.prefix(player)).thenReturn("&6[VIP]");
        var service = new NameplateService(permissions, afk, () -> true);
        assertEquals("", service.snapshot(player).prefix()); assertTrue(service.snapshot(player).afk());
        when(permissions.has(player, Permissions.NAMETAG_PREFIX)).thenReturn(true);
        assertEquals("&6[VIP]", service.snapshot(player).prefix());
        when(permissions.prefix(player)).thenReturn("x".repeat(1000));
        assertEquals(256, service.snapshot(player).prefix().length());
        var disabled = new NameplateService(permissions, afk, () -> false).snapshot(player);
        assertEquals("", disabled.prefix()); assertFalse(disabled.afk());
    }
    @Test void clientboundCodecRoundTripsAndRejectsOversizedMetadata() {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            var value = new NameplatePayload(UUID.randomUUID(), "&6[VIP]", true);
            NameplatePayload.CODEC.encode(buffer, value); assertEquals(value, NameplatePayload.CODEC.decode(buffer));
            buffer.clear(); buffer.writeUUID(value.player()); buffer.writeUtf("x".repeat(257)); buffer.writeBoolean(true);
            assertThrows(RuntimeException.class, () -> NameplatePayload.CODEC.decode(buffer));
        } finally { buffer.release(); }
    }
}
