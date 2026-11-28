package uk.co.crimecraft.crimeserveressentials.module.audit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class AuditStoreTest {
    @TempDir Path directory;
    private AuditRecord row(String actor,String name,String action,int x,int z,String tx,String before) {
        return new AuditRecord(0,1000,actor,name,action,"modded:moon",x,64,z,"mod:machine","amount=9223372036854775807",before,"after",tx);
    }
    private AuditQuery query(String actor,Integer cx,Integer cz,String tx) { return new AuditQuery(0,actor,null,"modded:moon",null,null,null,cx,cz,tx,100,0); }
    @Test void restartPreservesNbtAndFiltersNegativeChunksAndTransactionLegs() throws Exception {
        var path=directory.resolve("audit.sqlite");
        try(var store=new AuditStore(path,100)) {
            store.append(List.of(row("a","Alice","wallet",-16,-1,"transfer","{components:{mod:wallet:123L}}"),
                    row("a","Alice","bank",-1,-16,"transfer","9223372036854775807"),row("b","Bob","block",0,0,"other","before"))).get(10,TimeUnit.SECONDS);
            assertTrue(store.healthy());
            var rows=store.query(query("alice",-1,-1,"transfer")).get(10,TimeUnit.SECONDS);
            assertEquals(2,rows.size()); assertEquals("bank",rows.getFirst().action());
            assertEquals("9223372036854775807",rows.getFirst().before());
            assertTrue(rows.getFirst().id()>rows.getLast().id());
            assertEquals("{components:{mod:wallet:123L}}",store.get(rows.getLast().id()).get().before());
        }
        try(var store=new AuditStore(path,100)) { assertEquals(3,store.query(query(null,null,null,null)).get(10,TimeUnit.SECONDS).size()); }
    }
    @Test void queryInputsCannotInjectSqlAndPaginationIsStable() throws Exception {
        try(var store=new AuditStore(directory.resolve("audit.sqlite"),100)) {
            store.append(List.of(row("a","Alice","bank",0,0,"t","0"),row("b","Bob","bank",0,0,"t","1"))).get();
            assertTrue(store.query(query("' OR 1=1 --",null,null,null)).get().isEmpty());
            var page=store.query(new AuditQuery(0,null,null,null,null,null,null,null,null,null,1,1)).get();
            assertEquals("Alice",page.getFirst().name());
            assertNull(store.get(10000).get());
        }
    }
    @Test void unavailableDatabaseIsReportedAndNeverAcknowledgesWrite() {
        try(var store=new AuditStore(directory,100)) {
            assertThrows(Exception.class,()->store.recoveryFinished().get(2,TimeUnit.SECONDS));
            assertThrows(Exception.class,()->store.append(List.of(row("a","A","block",0,0,"t",""))).get(10,TimeUnit.SECONDS));
            assertFalse(store.healthy()); assertTrue(store.status().contains("failures="));
            assertEquals(0, store.statistics().bufferedBytes());
        }
    }
    @Test void malformedTransactionIsQuarantinedWithoutLosingOtherTransactionsOrTheirOrder() throws Exception {
        var file = directory.resolve("quarantine.sqlite");
        var valid1 = row("a", "First", "block", 0, 0, "good1", "ok");
        var badLeg1 = row("b", "Bad", "bank", 0, 0, "bad", "valid leg");
        var valid2 = row("c", "Second", "block", 0, 0, "good2", "ok");
        var badLeg2 = row("b", "Bad", "bank", 0, 0, "bad", "\uD800");
        try (var store = new AuditStore(file, 100)) {
            assertThrows(java.util.concurrent.ExecutionException.class, () -> store.append(List.of(valid1, badLeg1, valid2, badLeg2)).get());
            var saved = store.query(query(null, null, null, null)).get();
            assertEquals(List.of("Second", "First"), saved.stream().map(AuditRecord::name).toList());
            assertEquals(2, store.statistics().written()); assertEquals(1, store.statistics().quarantined());
            assertEquals(0, store.statistics().bufferedBytes()); assertFalse(store.healthy());
        }
        try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + file);
             var statement = connection.createStatement(); var rows = statement.executeQuery("SELECT tx,records,payload FROM audit_quarantine")) {
            assertTrue(rows.next()); assertEquals("bad", rows.getString(1)); assertEquals(2, rows.getInt(2));
            assertEquals(List.of(badLeg1, badLeg2), AuditQuarantine.decode(rows.getBytes(3)));
        }
        try (var store = new AuditStore(file, 100)) {
            assertEquals(2, store.query(query(null, null, null, null)).get().size()); assertEquals(1, store.statistics().quarantined());
        }
    }
    @Test void emptyTransactionIdsDoNotGroupUnrelatedRecords() throws Exception {
        try (var store = new AuditStore(directory.resolve("empty.sqlite"), 100)) {
            assertThrows(Exception.class, () -> store.append(List.of(row("a", "Good", "block", 0, 0, "", "ok"), row("b", "Bad", "block", 0, 0, "", "\uDC00"))).get());
            assertEquals("Good", store.query(query(null, null, null, null)).get().getFirst().name());
        }
    }
    @Test void byteBudgetCoversStagedEventsAndReleasesOnSuccessFailureAndShutdownRejection() throws Exception {
        var record = row("a", "A", "block", 0, 0, "t", "value"); long size = AuditStore.estimate(record);
        try (var store = new AuditStore(directory.resolve("budget.sqlite"), 100, size * 2)) {
            store.query(query(null, null, null, null)).get();
            assertTrue(store.retain(record)); assertTrue(store.retain(record)); assertFalse(store.retain(record));
            assertEquals(size * 2, store.statistics().bufferedBytes());
            assertThrows(Exception.class, () -> store.append(List.of(record)).get());
            assertEquals(size * 2, store.statistics().bufferedBytes());
            store.appendReserved(List.of(record, record), size * 2).get(); assertEquals(0, store.statistics().bufferedBytes());
            var invalid = row("a", "A", "block", 0, 0, "bad", "\uD800");
            assertThrows(Exception.class, () -> store.append(List.of(invalid)).get()); assertEquals(0, store.statistics().bufferedBytes());
            store.close();
            assertThrows(Exception.class, () -> store.append(List.of(record)).get()); assertEquals(0, store.statistics().bufferedBytes());
        }
    }
    @Test void oversizedQuarantinePayloadKeepsFailureMetadataAndUnrelatedRecords() throws Exception {
        var file = directory.resolve("large-quarantine.sqlite");
        try (var store = new AuditStore(file, 100)) {
            assertThrows(Exception.class, () -> store.append(List.of(row("a", "A", "block", 0, 0, "large", "x".repeat(5 * 1024 * 1024) + "\uD800"), row("b", "B", "block", 0, 0, "good", "ok"))).get());
            assertEquals(1, store.query(query(null, null, null, null)).get().size());
        }
        try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + file);
             var statement = connection.createStatement(); var rows = statement.executeQuery("SELECT reason,payload FROM audit_quarantine")) {
            assertTrue(rows.next()); assertTrue(rows.getString(1).contains("payload omitted")); assertNull(rows.getBytes(2));
        }
    }
    @Test void fullQuarantineDoesNotDiscardValidTransactionsOrEvictOldEvidence() throws Exception {
        var file = directory.resolve("full-quarantine.sqlite");
        try (var store = new AuditStore(file, 100)) { store.query(query(null, null, null, null)).get(); }
        try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + file); var statement = connection.createStatement()) {
            statement.execute("WITH RECURSIVE n(x) AS (SELECT 1 UNION ALL SELECT x+1 FROM n WHERE x<1000) INSERT INTO audit_quarantine(time,tx,records,reason,payload) SELECT 1,'old',1,'old evidence',NULL FROM n");
        }
        try (var store = new AuditStore(file, 100)) {
            assertThrows(Exception.class, () -> store.append(List.of(row("a", "A", "block", 0, 0, "bad", "\uD800"), row("b", "B", "block", 0, 0, "good", "ok"))).get());
            assertEquals(1, store.query(query(null, null, null, null)).get().size());
            assertEquals(1000, store.statistics().quarantined()); assertFalse(store.healthy());
        }
    }
}
