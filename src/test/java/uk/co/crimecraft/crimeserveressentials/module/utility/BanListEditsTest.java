package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.authlib.GameProfile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.players.*;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BanListEditsTest {
    @TempDir Path directory;
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @Test void nativeUserBanEditsRetainOtherEntriesAndSurviveReload() throws Exception {
        var file = directory.resolve("bans.json"); var bans = new UserBanList(file.toFile());
        var old = new GameProfile(UUID.randomUUID(), "Existing"); var target = new GameProfile(UUID.randomUUID(), "Target");
        bans.add(new UserBanListEntry(old));
        var expiry = new Date((System.currentTimeMillis() / 1000 + 3600) * 1000);
        BanListEdits.replace(bans, target, new UserBanListEntry(target, new Date(), "Staff", expiry, "Reason"));
        var reloaded = new UserBanList(file.toFile()); reloaded.load();
        assertTrue(reloaded.isBanned(old)); assertEquals("Reason", reloaded.get(target).getReason());
        assertEquals(expiry, reloaded.get(target).getExpires()); assertEquals("Staff", reloaded.get(target).getSource());
        BanListEdits.replace(bans, target, null);
        reloaded = new UserBanList(file.toFile()); reloaded.load();
        assertTrue(reloaded.isBanned(old)); assertFalse(reloaded.isBanned(target));
    }
    @Test void nativeIpBanEditsSurviveReloadAndRetainReasons() throws Exception {
        var file = directory.resolve("ip-bans.json"); var bans = new IpBanList(file.toFile());
        BanListEdits.replace(bans, "192.0.2.1", new IpBanListEntry("192.0.2.1", new Date(), "Staff", null, "Reason"));
        var reloaded = new IpBanList(file.toFile()); reloaded.load();
        assertEquals("Reason", reloaded.get("192.0.2.1").getReason());
        BanListEdits.replace(bans, "192.0.2.1", null);
        reloaded = new IpBanList(file.toFile()); reloaded.load(); assertNull(reloaded.get("192.0.2.1"));
    }
    @Test void failedAtomicUserReplacementPreservesMemoryAndOriginalFileAndAllowsRetry() throws Exception {
        var file = directory.resolve("bans.json").toAbsolutePath(); var bans = new UserBanList(file.toFile());
        var target = new GameProfile(UUID.randomUUID(), "Target");
        var original = new UserBanListEntry(target); bans.add(original); byte[] before = Files.readAllBytes(file);
        try (var files = mockStatic(Files.class, call -> {
            if (call.getMethod().getName().equals("move")) throw new IOException("Atomic replacement failed");
            return call.callRealMethod();
        })) {
            assertThrows(IOException.class, () -> BanListEdits.replace(bans, target, null));
        }
        assertSame(original, bans.get(target)); assertArrayEquals(before, Files.readAllBytes(file));
        try (var files = Files.list(directory)) { assertEquals(1, files.count(), "Temporary files must be cleaned up"); }
        BanListEdits.replace(bans, target, null); assertFalse(bans.isBanned(target));
    }
    @Test void failedAtomicIpBanInsertionPreservesMemoryAndOriginalFile() throws Exception {
        var file = directory.resolve("ip-bans.json").toAbsolutePath(); var bans = new IpBanList(file.toFile());
        bans.add(new IpBanListEntry("192.0.2.1")); byte[] before = Files.readAllBytes(file);
        try (var files = mockStatic(Files.class, call -> {
            if (call.getMethod().getName().equals("move")) throw new IOException("Atomic replacement failed");
            return call.callRealMethod();
        })) {
            assertThrows(IOException.class, () -> BanListEdits.replace(bans, "192.0.2.2", new IpBanListEntry("192.0.2.2")));
        }
        assertNull(bans.get("192.0.2.2")); assertNotNull(bans.get("192.0.2.1"));
        assertArrayEquals(before, Files.readAllBytes(file));
    }
}
