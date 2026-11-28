package uk.co.crimecraft.crimeserveressentials.module.audit;

import java.nio.file.Path;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AuditCompressionPurgeTest {
    @TempDir Path directory;
    private AuditRecord row(long time,String tx,String value) {
        return new AuditRecord(0,time,"actor","Calemi","block","minecraft:overworld",1,64,2,"minecraft:stone",value,value,value,tx);
    }
    private AuditQuery all() { return new AuditQuery(0,null,null,null,null,null,null,null,null,null,100,0); }
    @Test void compressedPayloadsAreLosslessAndSmallValuesAvoidGzipOverhead() throws Exception {
        String value="{components:{name:\"Calemi — 💎\",mod:data:\""+"large repeated component ".repeat(1000)+"\"}}";
        byte[] bytes=AuditPayload.encode(value); assertEquals(1,bytes[0]); assertTrue(bytes.length<value.length()/10);assertEquals(value,AuditPayload.decode(bytes));
        assertEquals(0,AuditPayload.encode("12")[0]);assertEquals("12",AuditPayload.decode(AuditPayload.encode("12")));
        assertEquals(0,AuditPayload.encode("").length);assertEquals("",AuditPayload.decode(new byte[0]));
        assertThrows(java.io.IOException.class,()->AuditPayload.encode("\uD800"));
        assertThrows(java.io.IOException.class,()->AuditPayload.decode(new byte[]{2}));
        assertThrows(java.io.IOException.class,()->AuditPayload.decode(new byte[]{1,1,2}));
        assertThrows(java.io.IOException.class,()->AuditPayload.decode(new byte[]{0,(byte)255}));
    }
    @Test void decompressionBombsAreBounded() throws Exception {
        var bytes=new java.io.ByteArrayOutputStream();bytes.write(1);
        try(var gzip=new java.util.zip.GZIPOutputStream(bytes)) {
            byte[] block=new byte[8192];for(int i=0;i<=AuditPayload.MAX_BYTES/block.length;i++)gzip.write(block);
        }
        assertThrows(java.io.IOException.class,()->AuditPayload.decode(bytes.toByteArray()));
    }
    @Test void newWritesAreBlobsAndRestartAndFiltersStillReturnFullSnapshots() throws Exception {
        Path file=directory.resolve("audit.sqlite");String value="modded inventory contents 💎 ".repeat(1000);
        try(var store=new AuditStore(file,100)) { store.append(List.of(row(1,"one",value))).get();assertEquals(value,store.query(all()).get().getFirst().before()); }
        try(var connection=DriverManager.getConnection("jdbc:sqlite:"+file);var statement=connection.createStatement();var rows=statement.executeQuery("SELECT typeof(before),payload_format,before FROM audit")) {
            assertTrue(rows.next());assertEquals("blob",rows.getString(1));assertEquals(1,rows.getInt(2));assertEquals(value,AuditPayload.decode(rows.getBytes(3)));
        }
        try(var store=new AuditStore(file,100)) { assertEquals(value,store.get(1).get().after());assertTrue(store.healthy()); }
    }
    @Test void legacySchemaAndRowsConvertInBatchesWithoutChangingIdsOrDeletingHistory() throws Exception {
        Path file=directory.resolve("legacy.sqlite");Class.forName("org.sqlite.JDBC");String payload="legacy NBT ".repeat(1000);
        try(var connection=DriverManager.getConnection("jdbc:sqlite:"+file);var statement=connection.createStatement()) {
            statement.execute("CREATE TABLE audit(id INTEGER PRIMARY KEY AUTOINCREMENT,time INTEGER,actor TEXT,name TEXT,action TEXT,dimension TEXT,x INTEGER,y INTEGER,z INTEGER,target TEXT,details TEXT,before TEXT,after TEXT,tx TEXT)");
            try(var insert=connection.prepareStatement("INSERT INTO audit VALUES(?,1,'actor','Calemi','block','minecraft:overworld',1,64,2,'minecraft:stone',?,?,?,'legacy')")) {
                for(int i=1;i<=35;i++){insert.setInt(1,i);insert.setString(2,payload);insert.setString(3,payload);insert.setString(4,payload);insert.addBatch();}insert.executeBatch();
            }
        }
        try(var store=new AuditStore(file,100)) {
            assertEquals(payload,store.get(35).get().before());
            store.append(List.of(row(2,"new","new payload"))).get();
            store.migrationFinished().get(10,TimeUnit.SECONDS);
            assertEquals(36,store.query(all()).get().size());assertEquals(payload,store.get(1).get().before());assertEquals("new payload",store.get(36).get().before());
            assertTrue(store.compressionStatus().contains("35 converted"));
        }
        try(var connection=DriverManager.getConnection("jdbc:sqlite:"+file);var statement=connection.createStatement();var rows=statement.executeQuery("SELECT count(*) FROM audit WHERE payload_format=1 AND typeof(before)='blob'")) { assertTrue(rows.next());assertEquals(36,rows.getInt(1)); }
    }
    @Test void purgePreservesNewRecordsBoundaryAndWholeTransactionsAndWritesItsOwnLog() throws Exception {
        Path file=directory.resolve("purge.sqlite");
        try(var store=new AuditStore(file,100)) {
            store.append(List.of(row(10,"old-batch","old1"),row(11,"old-batch","old2"),row(10,"crossing","old3"),row(100,"crossing","new1"),row(100,"boundary","boundary"))).get();
            var preview=store.previewPurge(100).get();assertEquals(2,preview.records());assertEquals(1,preview.protectedRecords());
            store.append(List.of(row(1,"late","added after preview"))).get();
            var result=store.purge(preview,"staff-uuid","Ashley",()->true).get();assertTrue(result.applied());assertEquals(2,result.removed());
            var remaining=store.query(all()).get();assertEquals(4,remaining.size());assertTrue(remaining.stream().anyMatch(r->r.before().equals("added after preview")));assertTrue(remaining.stream().noneMatch(r->r.transaction().equals("old-batch")));
            assertTrue(store.healthy());
        }
        try(var connection=DriverManager.getConnection("jdbc:sqlite:"+file);var statement=connection.createStatement();var rows=statement.executeQuery("SELECT actor,cutoff,max_id,removed FROM audit_purges")) { assertTrue(rows.next());assertEquals("staff-uuid",rows.getString(1));assertEquals(100,rows.getLong(2));assertEquals(5,rows.getLong(3));assertEquals(2,rows.getLong(4)); }
    }
    @Test void authorizationAndChangedSelectionRejectPurgeWithoutDeletingAnything() throws Exception {
        try(var store=new AuditStore(directory.resolve("guard.sqlite"),100)) {
            store.append(List.of(row(1,"batch","old"))).get();var preview=store.previewPurge(100).get();
            assertFalse(store.purge(preview,"a","A",()->false).get().applied());assertNotNull(store.get(1).get());
            store.append(List.of(row(1,"batch","newly linked"))).get();
            assertFalse(store.purge(preview,"a","A",()->true).get().applied());assertEquals(2,store.query(all()).get().size());assertTrue(store.healthy());
        }
    }
    @Test void noAutomaticAuditRetentionAndEmptyTransactionsAreIndependent() throws Exception {
        try(var store=new AuditStore(directory.resolve("indefinite.sqlite"),100)) {
            store.append(List.of(row(1,"","ancient"),row(System.currentTimeMillis(),"","current"))).get();
            assertEquals(2,store.query(all()).get().size());var preview=store.previewPurge(100).get();assertEquals(1,preview.records());
            assertTrue(store.purge(preview,"a","A",()->true).get().applied());assertEquals("current",store.query(all()).get().getFirst().before());
        }
    }
    @Test void calendarCutoffsHandleMonthEndsLeapYearsAndRejectOtherAges() {
        Instant now=Instant.parse("2024-03-31T12:00:00Z");
        assertEquals(Instant.parse("2024-03-24T12:00:00Z").toEpochMilli(),AuditPurgeAge.cutoff("7d",now));
        assertEquals(Instant.parse("2024-02-29T12:00:00Z").toEpochMilli(),AuditPurgeAge.cutoff("1m",now));
        assertEquals(Instant.parse("2023-09-30T12:00:00Z").toEpochMilli(),AuditPurgeAge.cutoff("6m",now));
        assertEquals(Instant.parse("2023-02-28T12:00:00Z").toEpochMilli(),AuditPurgeAge.cutoff("1y",Instant.parse("2024-02-29T12:00:00Z")));
        assertThrows(IllegalArgumentException.class,()->AuditPurgeAge.cutoff("1d",now));
    }
}
