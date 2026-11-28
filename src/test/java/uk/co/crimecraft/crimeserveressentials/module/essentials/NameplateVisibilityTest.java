package uk.co.crimecraft.crimeserveressentials.module.essentials;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import uk.co.crimecraft.crimeserveressentials.module.afk.ManualAfkService;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NameplateVisibilityTest {
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void revealingAPlayerMustRefreshMetadataAndSuppressUnchangedUpdates(boolean hiddenOnJoin) {
        var target = mock(ServerPlayer.class); var viewer = mock(ServerPlayer.class);
        var targetId = UUID.randomUUID(); var viewerId = UUID.randomUUID();
        when(target.getUUID()).thenReturn(targetId); when(viewer.getUUID()).thenReturn(viewerId);
        target.connection = mock(ServerGamePacketListenerImpl.class); viewer.connection = mock(ServerGamePacketListenerImpl.class);
        when(target.connection.hasChannel(NameplatePayload.TYPE)).thenReturn(true); when(viewer.connection.hasChannel(NameplatePayload.TYPE)).thenReturn(true);
        var server = mock(MinecraftServer.class); var players = mock(PlayerList.class);
        when(server.getPlayerList()).thenReturn(players); when(players.getPlayers()).thenReturn(List.of(target, viewer));
        when(viewer.getServer()).thenReturn(server);
        var permissions = mock(PermissionService.class); when(permissions.has(target, Permissions.NAMETAG_PREFIX)).thenReturn(true);
        var prefix = new AtomicReference<>("[Old]"); when(permissions.prefix(target)).thenAnswer(call -> prefix.get());
        var afk = mock(ManualAfkService.class);
        var service = new NameplateService(permissions, afk, () -> true);
        var bus = BusBuilder.builder().build(); service.registerEvents(bus);
        var hidden = new AtomicBoolean(hiddenOnJoin); var received = new ArrayList<NameplatePayload>();
        try (var state = mockStatic(PlayerState.class); var packets = mockStatic(PacketDistributor.class, call -> {
            if (call.getMethod().getName().equals("sendToPlayer") && call.getArgument(0) == viewer
                    && call.getArgument(1) instanceof NameplatePayload payload && payload.player().equals(targetId)) received.add(payload);
            return null;
        })) {
            state.when(() -> PlayerState.hidden(targetId, viewerId)).thenAnswer(call -> hidden.get());
            var tick = new ServerTickEvent.Post(() -> true, server);
            bus.post(new PlayerEvent.PlayerLoggedInEvent(viewer));
            bus.post(tick);
            if (hiddenOnJoin) assertTrue(received.isEmpty()); else assertEquals("[Old]", received.getLast().prefix());
            received.clear();
            hidden.set(true); prefix.set("[New]"); bus.post(tick); assertTrue(received.isEmpty());
            hidden.set(false); bus.post(tick);
            assertEquals(List.of(new NameplatePayload(targetId, "[New]", false)), received, "Viewer retains stale prefix after unvanish");
            received.clear(); bus.post(tick); assertTrue(received.isEmpty());
            hidden.set(true); when(permissions.has(target, Permissions.NAMETAG_PREFIX)).thenReturn(false);
            when(afk.isAway(target)).thenReturn(true); bus.post(tick); assertTrue(received.isEmpty());
            hidden.set(false); bus.post(tick);
            assertEquals(List.of(new NameplatePayload(targetId, "", true)), received);
            received.clear();
            // A visibility-only change must refresh too, even when the target's metadata is unchanged.
            hidden.set(true); bus.post(tick); hidden.set(false); bus.post(tick);
            assertEquals(List.of(new NameplatePayload(targetId, "", true)), received);
            received.clear();
            bus.post(new PlayerEvent.PlayerLoggedInEvent(viewer));
            assertEquals(List.of(new NameplatePayload(targetId, "", true)), received, "Reconnecting viewers need fresh metadata");
        }
    }
}

