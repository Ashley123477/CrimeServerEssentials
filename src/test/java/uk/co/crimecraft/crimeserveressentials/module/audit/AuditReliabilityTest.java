package uk.co.crimecraft.crimeserveressentials.module.audit;

import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AuditReliabilityTest {
    @TempDir Path directory;
    private AuditRecord row(String tx) { return new AuditRecord(0,1000,"actor","Player","bank","minecraft:overworld",0,64,0,"account","details","100","75",tx); }
    private AuditQuery all() { return new AuditQuery(0,null,null,null,null,null,null,null,null,null,20001,0); }
    private void sql(Path file,String sql) throws Exception { try(var db=DriverManager.getConnection("jdbc:sqlite:"+file);var s=db.createStatement()){s.execute(sql);} }
    @Test void transientFailureRetriesAndCommitsExactlyOnceWithoutReleasingItsReservationEarly() throws Exception {
        Path file=directory.resolve("audit.sqlite");
        try(var store=new AuditStore(file,100)) {
            store.recoveryFinished().get();
            sql(file,"CREATE TRIGGER reject_write BEFORE INSERT ON audit BEGIN SELECT RAISE(ABORT,'temporary failure'); END");
            var write=store.append(List.of(row("retry")));
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(store.statistics().retries()==0&&System.nanoTime()<deadline)Thread.sleep(5);
            assertFalse(write.isDone()); assertTrue(store.statistics().bufferedBytes()>0);
            sql(file,"DROP TRIGGER reject_write");
            write.get(10,TimeUnit.SECONDS);
            assertEquals(1,store.query(all()).get().size()); assertEquals(0,store.statistics().bufferedBytes());
            assertTrue(store.statistics().retries()>0); assertEquals(0,store.statistics().pendingJournal());
        }
    }
    @Test void exhaustedWriteSurvivesRestartAndIsReplayedWithoutDuplicates() throws Exception {
        Path file=directory.resolve("audit.sqlite");
        try(var store=new AuditStore(file,100)) {
            store.recoveryFinished().get();
            sql(file,"CREATE TRIGGER reject_write BEFORE INSERT ON audit BEGIN SELECT RAISE(ABORT,'persistent failure'); END");
            assertThrows(ExecutionException.class,()->store.append(List.of(row("restart"))).get(10,TimeUnit.SECONDS));
            assertEquals(1,store.statistics().pendingJournal()); assertEquals(0,store.statistics().bufferedBytes());
        }
        sql(file,"DROP TRIGGER reject_write");
        try(var store=new AuditStore(file,100)) { store.recoveryFinished().get(10,TimeUnit.SECONDS);assertEquals(1,store.query(all()).get().size());assertEquals(0,store.statistics().pendingJournal()); }
        try(var store=new AuditStore(file,100)) { store.recoveryFinished().get();assertEquals(1,store.query(all()).get().size()); }
    }
    @Test void committedBatchWithLeftoverJournalDoesNotDuplicateItsRecords() throws Exception {
        Path file=directory.resolve("audit.sqlite"); UUID id;
        try(var store=new AuditStore(file,100)) {
            store.append(List.of(row("commit-ambiguity"))).get();
            try(var db=DriverManager.getConnection("jdbc:sqlite:"+file);var s=db.createStatement();var rows=s.executeQuery("SELECT id FROM audit_batches")){assertTrue(rows.next());id=UUID.fromString(rows.getString(1));}
        }
        new AuditRetryJournal(directory.resolve("audit-retry")).save(new AuditRetryJournal.Batch(id,List.of(row("commit-ambiguity")),List.of()));
        try(var store=new AuditStore(file,100)){store.recoveryFinished().get();assertEquals(1,store.query(all()).get().size());assertEquals(0,store.statistics().pendingJournal());}
    }
    @Test void corruptJournalIsPreservedAndReportedInsteadOfReplayed() throws Exception {
        Path journal=directory.resolve("audit-retry");Files.createDirectories(journal);Path file=journal.resolve(UUID.randomUUID()+".pending");Files.write(file,new byte[]{1,2,3});
        try(var store=new AuditStore(directory.resolve("audit.sqlite"),100)) {
            assertThrows(ExecutionException.class,()->store.recoveryFinished().get());assertTrue(Files.exists(file));assertFalse(store.healthy());assertEquals(1,store.statistics().pendingJournal());
        }
    }
    @Test void pendingRetryEvidenceBlocksPurgeUntilReplayIsResolved() throws Exception {
        Path file=directory.resolve("audit.sqlite");
        try(var store=new AuditStore(file,100)) {
            store.append(List.of(row("old"))).get();var preview=store.previewPurge(2000).get();
            sql(file,"CREATE TRIGGER reject_write BEFORE INSERT ON audit BEGIN SELECT RAISE(ABORT,'failure'); END");
            assertThrows(ExecutionException.class,()->store.append(List.of(row("pending"))).get());
            assertFalse(store.purge(preview,"staff","Staff",()->true).get().applied());assertEquals(1,store.query(all()).get().size());
        }
    }
    @Test void backfilledHistoryUsesEventTimeBeforeInsertionId() throws Exception {
        try(var store=new AuditStore(directory.resolve("audit.sqlite"),100)) {
            store.append(List.of(row("newer"))).get();
            store.append(List.of(new AuditRecord(0,900,"actor","P","bank","minecraft:overworld",0,64,0,"account","older event","100","75","older"))).get();
            assertEquals(List.of("newer","older"),store.query(all()).get().stream().map(AuditRecord::transaction).toList());
        }
    }
    @Test void sustainedBatchesKeepOrderAndReleaseTheirSharedBudget() throws Exception {
        try(var store=new AuditStore(directory.resolve("audit.sqlite"),100)) {
            var writes=new ArrayList<CompletableFuture<Void>>();
            for(int batch=0;batch<20;batch++) {
                var records=new ArrayList<AuditRecord>();
                for(int i=0;i<500;i++){String tx="load-"+batch+"-"+i;records.add(row(tx));records.add(row(tx));}
                writes.add(store.append(records));assertTrue(store.statistics().bufferedBytes()<=store.statistics().bufferLimit());
            }
            CompletableFuture.allOf(writes.toArray(CompletableFuture[]::new)).get(30,TimeUnit.SECONDS);
            assertEquals(20000,store.query(all()).get().size());assertEquals(0,store.statistics().bufferedBytes());assertTrue(store.healthy());
        }
    }
    @Test void quarantineExportAndAcknowledgementPreserveEvidenceAndEnforceLateAuthorization() throws Exception {
        Path file=directory.resolve("audit.sqlite");
        var bad=new AuditRecord(0,1,"a","P","block","minecraft:overworld",0,64,0,"stone","\uD800","","","bad");
        try(var store=new AuditStore(file,100)) {
            assertThrows(Exception.class,()->store.append(List.of(bad)).get());
            var entry=store.listQuarantine(1,false).get().getFirst();
            assertThrows(ExecutionException.class,()->store.exportQuarantine(entry.id(),()->false).get());
            var checks=new java.util.concurrent.atomic.AtomicInteger();
            assertThrows(ExecutionException.class,()->store.exportQuarantine(entry.id(),()->checks.incrementAndGet()==1).get());
            var exported=store.exportQuarantine(entry.id(),()->true).get();
            Path archive=directory.resolve("audit-exports").resolve(exported.filename());assertTrue(Files.isRegularFile(archive));
            try(var zip=new java.util.zip.ZipFile(archive.toFile())) { var payload=zip.getInputStream(zip.getEntry("payload.cseq")).readAllBytes();assertEquals(List.of(bad),AuditQuarantine.decode(payload)); }
            assertFalse(store.acknowledgeQuarantine(entry.id(),"Reviewer","reviewed",()->false).get());
            assertTrue(store.acknowledgeQuarantine(entry.id(),"Reviewer UUID","exported and reviewed",()->true).get());
            assertFalse(store.acknowledgeQuarantine(entry.id(),"Other","overwrite",()->true).get());
            assertTrue(store.listQuarantine(1,false).get().isEmpty());var reviewed=store.listQuarantine(1,true).get().getFirst();
            assertEquals("Reviewer UUID",reviewed.actor());assertEquals("exported and reviewed",reviewed.review());assertEquals(0,store.statistics().quarantined());
        }
        try(var store=new AuditStore(file,100)){store.recoveryFinished().get();assertEquals(0,store.statistics().quarantined());assertEquals(1,store.listQuarantine(1,true).get().size());}
    }
}
