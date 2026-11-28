package uk.co.crimecraft.crimeserveressentials.module.audit;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AuditRecoveryTest {
    @TempDir Path directory;
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    private String snapshot(String state) { return new BlockSnapshot("{Name:\"minecraft:" + state + "\"}", "").encode(); }
    private AuditRecord row(String tx, String before, String after) {
        return new AuditRecord(0, 1000, "actor", "Player", "block", "minecraft:overworld", 0, 64, 0, "", "", snapshot(before), snapshot(after), tx);
    }
    @Test void restartMustPreserveEventOrderForEqualTimestampBatches() throws Exception {
        var journal = new AuditRetryJournal(directory.resolve("audit-retry"));
        // Saved in chronological order; UUID lexical order is deliberately the opposite.
        journal.save(new AuditRetryJournal.Batch(UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff"), List.of(row("earlier", "air", "stone")), List.of()));
        journal.save(new AuditRetryJournal.Batch(UUID.fromString("00000000-0000-0000-0000-000000000001"), List.of(row("later", "stone", "dirt")), List.of()));
        try (var store = new AuditStore(directory.resolve("audit.sqlite"), 100)) {
            store.recoveryFinished().get(10, TimeUnit.SECONDS);
            var rows = store.query(new AuditQuery(0, null, null, null, null, null, null, null, null, null, 10, 0)).get();
            assertAll(
                () -> assertEquals(List.of("later", "earlier"), rows.stream().map(AuditRecord::transaction).toList()),
                () -> assertEquals(1, RollbackPlan.reduce(rows, false).changes().size(), "Valid rollback chain was excluded after replay reordered it"));
        }
    }
    @Test void validJournalMustRecoverAtTheSupportedMinimumQueueCapacity() throws Exception {
        var journal = new AuditRetryJournal(directory.resolve("audit-retry"));
        // All batches fit the documented 128-file journal budget, but exceed queueCapacity=100.
        for (int i = 1; i <= 128; i++) journal.save(new AuditRetryJournal.Batch(new UUID(0, i), List.of(row("batch-" + i, "air", "stone")), List.of()));
        long budget = AuditStore.estimate(row("batch-128", "air", "stone")) + 16;
        try (var store = new AuditStore(directory.resolve("audit.sqlite"), 100, budget)) {
            assertDoesNotThrow(() -> store.recoveryFinished().get(15, TimeUnit.SECONDS));
            assertEquals(0, store.statistics().pendingJournal());
            assertEquals(0, store.statistics().bufferedBytes());
            assertEquals(128, store.statistics().written());
            assertTrue(store.healthy());
        }
    }

    @Test void failedOlderBatchKeepsItsOrderBehindNewerCommittedEvents() throws Exception {
        Path file = directory.resolve("audit.sqlite");
        try (var store = new AuditStore(file, 100)) {
            store.recoveryFinished().get();
            sql(file, "CREATE TRIGGER reject_write BEFORE INSERT ON audit BEGIN SELECT RAISE(ABORT,'failure'); END");
            assertThrows(java.util.concurrent.ExecutionException.class, () -> store.append(List.of(row("earlier", "air", "stone"))).get());
            sql(file, "DROP TRIGGER reject_write");
            store.append(List.of(row("later", "stone", "dirt"))).get();
        }
        try (var store = new AuditStore(file, 100)) {
            store.recoveryFinished().get();
            var rows = store.query(new AuditQuery(0, null, null, null, null, null, null, null, null, null, 10, 0)).get();
            assertEquals(List.of("later", "earlier"), rows.stream().map(AuditRecord::transaction).toList());
            assertEquals(1, RollbackPlan.reduce(rows, false).changes().size());
            store.append(List.of(row("latest", "dirt", "sand"))).get();
            assertEquals("latest", store.query(new AuditQuery(0, null, null, null, null, null, null, null, null, null, 10, 0)).get().getFirst().transaction());
        }
    }

    @Test void versionOneJournalsStillRecoverInFileChronology() throws Exception {
        var journal = new AuditRetryJournal(directory.resolve("audit-retry"));
        UUID earlier = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff"), later = new UUID(0, 1);
        legacyJournal(journal, earlier, row("earlier", "air", "stone"), 1000);
        legacyJournal(journal, later, row("later", "stone", "dirt"), 2000);
        try (var store = new AuditStore(directory.resolve("audit.sqlite"), 100)) {
            store.recoveryFinished().get();
            var rows = store.query(new AuditQuery(0, null, null, null, null, null, null, null, null, null, 10, 0)).get();
            assertEquals(List.of("later", "earlier"), rows.stream().map(AuditRecord::transaction).toList());
        }
    }

    private void legacyJournal(AuditRetryJournal journal, UUID id, AuditRecord row, long modified) throws Exception {
        java.nio.file.Files.createDirectories(journal.path(id).getParent());
        var bytes = new java.io.ByteArrayOutputStream();
        try (var out = new java.io.DataOutputStream(bytes)) {
            out.writeInt(1); out.writeUTF(id.toString());
            byte[] payload = AuditQuarantine.encode(List.of(row));
            out.writeInt(payload.length); out.write(payload); out.writeInt(0);
        }
        byte[] body = bytes.toByteArray();
        bytes.write(java.security.MessageDigest.getInstance("SHA-256").digest(body));
        java.nio.file.Files.write(journal.path(id), bytes.toByteArray());
        java.nio.file.Files.setLastModifiedTime(journal.path(id), java.nio.file.attribute.FileTime.fromMillis(modified));
    }

    private void sql(Path file, String command) throws Exception {
        try (var db = java.sql.DriverManager.getConnection("jdbc:sqlite:" + file); var statement = db.createStatement()) { statement.execute(command); }
    }
}

