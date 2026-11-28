package uk.co.crimecraft.crimeserveressentials.module.snapshot;

import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SnapshotStoreTest {
    @TempDir Path directory;
    private CompoundTag data(String text) {
        var tag = new CompoundTag(); tag.putString("components", text); tag.putInt("count", 64); return tag;
    }
    @Test void compressionIsLosslessAndReducesRepeatedComponentData() throws Exception {
        var original = data("mod:wallet component with lots of repeated text ".repeat(1000));
        byte[] compressed = SnapshotStore.encode(original);
        assertTrue(compressed.length < original.toString().length() / 10);
        assertEquals(original, SnapshotStore.decode(compressed));
    }
    @Test void changedOnlySnapshotsSurviveRestartAndUnchangedChecksDoNotDuplicate() throws Exception {
        var path = directory.resolve("snapshots.sqlite"); var player = UUID.randomUUID(); long now = System.currentTimeMillis(); long first, second;
        try (var store = new SnapshotStore(path)) {
            first = store.save(player, "Calemi", data("first"), "periodic", now, false).get(10, TimeUnit.SECONDS);
            assertEquals(first, store.save(player, "Calemi", data("first"), "periodic", now + 1000, false).get());
            second = store.save(player, "Calemi", data("second"), "periodic", now + 2000, false).get();
            assertNotEquals(first, second);
            var rows = store.list("calemi", 0, now + 3000, 1, now).get();
            assertEquals(2, rows.size()); assertEquals(second, rows.getFirst().id());
            assertEquals(now + 1000, rows.getLast().checked());
            assertTrue(store.list("' OR 1=1 --", 0, now + 3000, 1, now).get().isEmpty());
        }
        try (var store = new SnapshotStore(path)) {
            assertEquals(data("first"), store.get(first, now).get().data());
            assertEquals(data("second"), store.get(second, now).get().data());
        }
    }
    @Test void retentionUsesLastVerifiedTimeAndExpiredSnapshotsCannotBeReadBeforePurge() throws Exception {
        long now = System.currentTimeMillis(); var player = UUID.randomUUID();
        try (var store = new SnapshotStore(directory.resolve("retention.sqlite"))) {
            long old = store.save(player, "Calemi", data("old"), "periodic", now - SnapshotStore.RETENTION - 1, false).get();
            long active = store.save(UUID.randomUUID(), "Ashley", data("active"), "periodic", now - SnapshotStore.RETENTION - 1, false).get();
            assertEquals(active, store.save(store.get(active, now - 1000).get().header().player(), "Ashley", data("active"), "periodic", now, false).get());
            assertNull(store.get(old, now).get());
            store.purge(now).get(); assertNotNull(store.get(active, now).get());
            assertEquals(1, store.list("Ashley", now - 1000, now + 1, 1, now).get().size());
            assertTrue(store.list(player.toString(), 0, now, 1, now).get().isEmpty());
        }
    }
    @Test void forcedBackupPersistsEvenWhenContentsUnchangedAndActionsAreDurable() throws Exception {
        long now = System.currentTimeMillis(); var player = UUID.randomUUID(); var staff = UUID.randomUUID();
        Path file = directory.resolve("backup.sqlite");
        try (var store = new SnapshotStore(file)) {
            long original = store.save(player, "Calemi", data("items"), "periodic", now, false).get();
            long backup = store.save(player, "Calemi", data("items"), "before_restore", now, true).get();
            assertNotEquals(original, backup);
            store.action(staff, player, original, backup, "restore", "intent", now).get();
            store.action(staff, player, original, backup, "restore", "applied", now).get();
        }
        try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + file); var statement = connection.createStatement()) {
            try (var rows = statement.executeQuery("PRAGMA auto_vacuum")) { assertTrue(rows.next()); assertEquals(2, rows.getInt(1), "Retention must support incremental free-page reclamation"); }
            try (var rows = statement.executeQuery("SELECT count(*) FROM snapshot_actions")) { assertTrue(rows.next()); assertEquals(2, rows.getInt(1)); }
            try (var rows = statement.executeQuery("SELECT typeof(payload) FROM snapshots")) { assertTrue(rows.next()); assertEquals("blob", rows.getString(1)); }
        }
    }
    @Test void oversizedAndCorruptPayloadsAreRejected() throws Exception {
        assertThrows(java.io.IOException.class, () -> SnapshotStore.encode(data("x".repeat(SnapshotStore.MAX_BYTES))));
        assertThrows(java.io.IOException.class, () -> SnapshotStore.decode(new byte[]{1,2,3}));
        assertThrows(java.io.IOException.class, () -> SnapshotStore.decode(new byte[SnapshotStore.MAX_BYTES + 1]));
    }
    @Test void failedStorageNeverAcknowledgesABackup() {
        try (var store = new SnapshotStore(directory)) {
            assertThrows(Exception.class, () -> store.save(UUID.randomUUID(), "A", data("x"), "before_copy", System.currentTimeMillis(), true).get(10, TimeUnit.SECONDS));
        }
    }
}
