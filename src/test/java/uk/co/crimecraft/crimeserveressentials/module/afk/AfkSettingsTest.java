package uk.co.crimecraft.crimeserveressentials.module.afk;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AfkSettingsTest {
    @TempDir Path dir;
    @Test void reloadReadsExactSettingsWithoutWriting() throws Exception {
        var file = dir.resolve("config.toml");
        String config = """
                [afk]
                enabled = true
                idleTimeoutMinutes = 2
                warningBeforeSeconds = 15
                warningMessage = "Idle {player} {remaining_seconds}"
                kickMessage = "Idle {idle_minutes}"
                """;
        Files.writeString(file, config);
        assertEquals(new AfkSettings(true, 2, 15, "Idle {player} {remaining_seconds}", "Idle {idle_minutes}"), AfkSettings.read(file));
        assertEquals(config, Files.readString(file));
        Files.writeString(file, config.replace("idleTimeoutMinutes = 2", "idleTimeoutMinutes = 0"));
        assertThrows(IllegalArgumentException.class, () -> AfkSettings.read(file));
        Files.writeString(file, "[afk]\nenabled = true\n");
        assertThrows(IllegalArgumentException.class, () -> AfkSettings.read(file));
    }
    @Test void serverPacketClassLoadsWithRequiredActivityHooks() throws Exception {
        var packetListener = Class.forName("net.minecraft.server.network.ServerGamePacketListenerImpl");
        assertTrue(java.util.Arrays.stream(packetListener.getDeclaredMethods())
                .anyMatch(method -> method.getName().contains("crimeserveressentials$move")), "AFK movement mixin must be transformed");
        assertTrue(java.util.Arrays.stream(packetListener.getDeclaredMethods())
                .anyMatch(method -> method.getName().contains("crimeserveressentials$interaction")), "AFK action mixin must be transformed");
    }
}
