package uk.co.crimecraft.crimeserveressentials.presentation;

import com.mojang.authlib.GameProfile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.PlayerList;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ServerListServiceTest {
    @TempDir Path directory;
    private final MinecraftServer server = mock(MinecraftServer.class);

    @AfterEach void reset() {
        var bus = BusBuilder.builder().build();
        new ServerListService().registerEvents(bus);
        bus.post(new ServerStoppedEvent(server));
    }

    private Path config(String content) throws Exception {
        return Files.writeString(directory.resolve("common.toml"), content);
    }

    private void apply(String content) throws Exception {
        ServerListService.prepareReload(config(content), server).run();
    }

    @Test void nativeStatusBuilderUsesFormattedMotdAndRetainsItsMetadata() throws Exception {
        apply("[serverlist]\nenabled=true\nline1='&#00b88c&lCrime'\nline2='&7Your city. Your story.'\n");
        var nativeServer = mock(MinecraftServer.class, CALLS_REAL_METHODS);
        var players = mock(PlayerList.class);
        when(players.getPlayers()).thenReturn(List.of());
        var playerList = MinecraftServer.class.getDeclaredField("playerList");
        playerList.setAccessible(true);
        playerList.set(nativeServer, players);
        doReturn(true).when(nativeServer).hidesOnlinePlayers();
        doReturn(40).when(nativeServer).getMaxPlayers();
        var builder = MinecraftServer.class.getDeclaredMethod("buildServerStatus");
        builder.setAccessible(true);
        var status = (ServerStatus) builder.invoke(nativeServer);
        assertEquals("Crime\nYour city. Your story.", status.description().getString());
        assertEquals(40, status.players().orElseThrow().max());
        assertEquals(0, status.players().orElseThrow().online());
        assertTrue(status.isModded());
        var segments = new java.util.ArrayList<net.minecraft.network.chat.Style>();
        status.description().visit((style, text) -> { if (!text.isBlank()) segments.add(style); return Optional.empty(); }, net.minecraft.network.chat.Style.EMPTY);
        assertEquals(0x00b88c, segments.getFirst().getColor().getValue());
        assertTrue(segments.getFirst().isBold());
        assertEquals(0xaaaaaa, segments.getLast().getColor().getValue());
        assertFalse(segments.getLast().isBold());
    }

    @Test void decorationPreservesPlayerSampleIconVersionAndSecureChat() throws Exception {
        apply("[serverlist]\nline1='First'\nline2='Second'\n");
        var original = new ServerStatus(Component.literal("Native"),
                Optional.of(new ServerStatus.Players(40, 1, List.of(new GameProfile(UUID.randomUUID(), "Visible")))),
                Optional.of(ServerStatus.Version.current()), Optional.of(new ServerStatus.Favicon(new byte[] {1, 2, 3})), true, true);
        var decorated = ServerListService.decorate(original);
        assertSame(original.players(), decorated.players());
        assertSame(original.version(), decorated.version());
        assertSame(original.favicon(), decorated.favicon());
        assertTrue(decorated.enforcesSecureChat());
        assertTrue(decorated.isModded());
        apply("[serverlist]\nenabled=false\n");
        assertSame(original, ServerListService.decorate(original));
    }

    @Test void reloadPreparesWithoutApplyingAndRejectsInvalidInputWithoutChangingLiveText() throws Exception {
        apply("[serverlist]\nline1='Old'\nline2=''\n");
        var original = new ServerStatus(Component.literal("Native"), Optional.empty(), Optional.empty(), Optional.empty(), false, false);
        var commit = ServerListService.prepareReload(config("[serverlist]\nline1='New'\nline2='Second'\n"), server);
        assertEquals("Old\n", ServerListService.decorate(original).description().getString());
        commit.run();
        assertEquals("New\nSecond", ServerListService.decorate(original).description().getString());
        verify(server, times(2)).invalidateStatus();
        for (var content : List.of("enabled='yes'", "line1=7", "line1=\"bad\\nline\"", "line2='" + "x".repeat(257) + "'")) {
            var path = config("[serverlist]\n" + content + "\n");
            assertThrows(IllegalArgumentException.class, () -> ServerListService.prepareReload(path, server));
        }
        assertEquals("New\nSecond", ServerListService.decorate(original).description().getString());
        verify(server, times(2)).invalidateStatus();
    }

    @Test void existingConfigsWithoutSectionReceiveDefaults() throws Exception {
        var defaults = ServerListService.read(config("[modules]\nutilities=true\n"));
        assertTrue(defaults.enabled());
        assertEquals("Calemi & Kray's Organized Crime\nYour city. Your story.", defaults.description().getString());
    }
}
