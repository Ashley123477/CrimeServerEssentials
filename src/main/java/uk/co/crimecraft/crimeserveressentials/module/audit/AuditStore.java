package uk.co.crimecraft.crimeserveressentials.module.audit;

import com.mojang.logging.LogUtils;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** One bounded worker owns SQLite. No JDBC work runs on the game tick thread. */
public final class AuditStore implements AutoCloseable {
    private final ThreadPoolExecutor worker;
    private final AtomicLong failures = new AtomicLong();
    public static final long DEFAULT_BUFFER_BYTES = 64L * 1024 * 1024;
    private final AtomicLong bufferedBytes = new AtomicLong();
    private final long bufferLimit;
    private final AuditRetryJournal journal;
    private final Path exportDirectory;
    private final CompletableFuture<Void> recovery = new CompletableFuture<>();
    private final Set<CompletableFuture<Void>> pendingWrites = ConcurrentHashMap.newKeySet();
    private final Set<UUID> journalBatches = new HashSet<>(), completedBatches = new HashSet<>();
    private volatile int pendingJournal;
    private volatile long retries;
    private volatile boolean closing;
    private volatile long quarantined;
    private Connection connection;
    private volatile String error = "";
    private volatile long written;
    private volatile boolean ready;
    private volatile long migrated, migrationSkipped;
    private volatile boolean migrationComplete;
    private long migrationCursor;
    private long nextOrder = 1;
    private final CompletableFuture<Void> migration = new CompletableFuture<>();

    public AuditStore(Path file, int capacity) {
        this(file, capacity, DEFAULT_BUFFER_BYTES);
    }
    AuditStore(Path file, int capacity, long bufferLimit) {
        if (bufferLimit < 1) throw new IllegalArgumentException("Audit buffer must be positive");
        this.bufferLimit = bufferLimit;
        this.journal = new AuditRetryJournal(file.toAbsolutePath().resolveSibling("audit-retry"));
        this.exportDirectory = file.toAbsolutePath().resolveSibling("audit-exports");
        worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(capacity), task -> {
            var thread = new Thread(task, "CrimeAudit database"); thread.setDaemon(true); return thread;
        });
        submit(() -> {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Class.forName("org.sqlite.JDBC");
            connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
            try (var s = connection.createStatement()) {
                s.execute("PRAGMA auto_vacuum=INCREMENTAL");
                s.execute("PRAGMA journal_mode=WAL"); s.execute("PRAGMA synchronous=FULL"); s.execute("PRAGMA busy_timeout=5000");
                s.execute("CREATE TABLE IF NOT EXISTS audit (id INTEGER PRIMARY KEY AUTOINCREMENT, time INTEGER NOT NULL, actor TEXT NOT NULL, name TEXT NOT NULL, action TEXT NOT NULL, dimension TEXT NOT NULL, x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL, target TEXT NOT NULL, details TEXT NOT NULL, before TEXT NOT NULL, after TEXT NOT NULL, tx TEXT NOT NULL, payload_format INTEGER NOT NULL DEFAULT 0)");
                boolean format = false;
                try (var columns = s.executeQuery("PRAGMA table_info(audit)")) { while (columns.next()) if (columns.getString("name").equals("payload_format")) format = true; }
                if (!format) s.execute("ALTER TABLE audit ADD COLUMN payload_format INTEGER NOT NULL DEFAULT 0");
                boolean ordered = false;
                try (var columns = s.executeQuery("PRAGMA table_info(audit)")) { while (columns.next()) if (columns.getString("name").equals("event_order")) ordered = true; }
                if (!ordered) s.execute("ALTER TABLE audit ADD COLUMN event_order INTEGER NOT NULL DEFAULT 0");
                // Also resumes a migration interrupted between adding the column and backfilling it.
                s.execute("UPDATE audit SET event_order=id WHERE event_order=0");
                try (var rows = s.executeQuery("SELECT coalesce(max(event_order),0) FROM audit")) { rows.next(); nextOrder = Math.addExact(rows.getLong(1), 1); }
                s.execute("CREATE INDEX IF NOT EXISTS audit_location ON audit(dimension,x,z,time)");
                s.execute("CREATE INDEX IF NOT EXISTS audit_actor ON audit(actor,time)");
                s.execute("CREATE INDEX IF NOT EXISTS audit_action ON audit(action,time)");
                s.execute("CREATE INDEX IF NOT EXISTS audit_transaction ON audit(tx)");
                s.execute("CREATE INDEX IF NOT EXISTS audit_time ON audit(time)");
                s.execute("CREATE INDEX IF NOT EXISTS audit_payload_format ON audit(payload_format,id)");
                s.execute("CREATE TABLE IF NOT EXISTS audit_purges(id INTEGER PRIMARY KEY AUTOINCREMENT,time INTEGER NOT NULL,actor TEXT NOT NULL,name TEXT NOT NULL,cutoff INTEGER NOT NULL,max_id INTEGER NOT NULL,removed INTEGER NOT NULL)");
                s.execute("CREATE TABLE IF NOT EXISTS audit_quarantine(id INTEGER PRIMARY KEY AUTOINCREMENT,time INTEGER NOT NULL,tx TEXT NOT NULL,records INTEGER NOT NULL,reason TEXT NOT NULL,payload BLOB)");
                var quarantineColumns = new HashSet<String>();
                try (var columns = s.executeQuery("PRAGMA table_info(audit_quarantine)")) { while (columns.next()) quarantineColumns.add(columns.getString("name")); }
                if (!quarantineColumns.contains("ack_time")) s.execute("ALTER TABLE audit_quarantine ADD COLUMN ack_time INTEGER NOT NULL DEFAULT 0");
                if (!quarantineColumns.contains("ack_actor")) s.execute("ALTER TABLE audit_quarantine ADD COLUMN ack_actor TEXT NOT NULL DEFAULT ''");
                if (!quarantineColumns.contains("ack_reason")) s.execute("ALTER TABLE audit_quarantine ADD COLUMN ack_reason TEXT NOT NULL DEFAULT ''");
                s.execute("CREATE TABLE IF NOT EXISTS audit_batches(id TEXT PRIMARY KEY,time INTEGER NOT NULL,written INTEGER NOT NULL,rejected INTEGER NOT NULL)");
                try (var rows = s.executeQuery("SELECT count(*) FROM audit_quarantine WHERE ack_time=0")) { rows.next(); quarantined = rows.getLong(1); }
            }
            ready = true; recoverJournal(); scheduleMigration(); return null;
        }).whenComplete((ignored, failure) -> { if (failure != null) recovery.completeExceptionally(failure); });
    }
    public CompletableFuture<Void> append(List<AuditRecord> records) {
        long bytes = records.stream().mapToLong(AuditStore::estimate).sum();
        if (!reserve(bytes)) return CompletableFuture.failedFuture(bufferFull());
        return appendReserved(records, bytes);
    }
    static long estimate(AuditRecord r) {
        long size = 256;
        for (String value : List.of(r.actor(), r.name(), r.action(), r.dimension(), r.target(), r.details(), r.before(), r.after(), r.transaction())) size += 2L * value.length();
        return size;
    }
    private boolean reserve(long bytes) {
        long used;
        do { used = bufferedBytes.get(); if (bytes > bufferLimit - used) return false; }
        while (!bufferedBytes.compareAndSet(used, used + bytes));
        return true;
    }
    boolean retain(AuditRecord record) { if (reserve(estimate(record))) return true; bufferFull(); return false; }
    void release(long bytes) { bufferedBytes.addAndGet(-bytes); }
    private RejectedExecutionException bufferFull() {
        var failure = new RejectedExecutionException("Audit pending payload budget exceeded (" + bufferLimit + " bytes)"); failed(failure); return failure;
    }
    CompletableFuture<Void> appendReserved(List<AuditRecord> records, long bytes) {
        return appendReserved(records, bytes, List.of());
    }
    public record AdmissionFailure(String transaction, int records, String reason) {}
    CompletableFuture<Void> appendReserved(List<AuditRecord> records, long bytes, List<AdmissionFailure> admissions) {
        return appendBatch(new AuditRetryJournal.Batch(UUID.randomUUID(), List.copyOf(records), List.copyOf(admissions)), bytes);
    }
    private CompletableFuture<Void> appendBatch(AuditRetryJournal.Batch batch, long bytes) {
        var result = new CompletableFuture<Void>();
        var finished = result.whenComplete((ignored, failure) -> release(bytes));
        pendingWrites.add(finished); finished.whenComplete((ignored, failure) -> pendingWrites.remove(finished));
        enqueueAttempt(batch, result, 0); return finished;
    }
    private void enqueueAttempt(AuditRetryJournal.Batch batch, CompletableFuture<Void> result, int attempt) {
        try { worker.execute(() -> attempt(batch, result, attempt)); }
        catch (RejectedExecutionException rejected) { failed(rejected); result.completeExceptionally(rejected); }
    }
    private void attempt(AuditRetryJournal.Batch batch, CompletableFuture<Void> result, int attempt) {
        try {
            if (batch.firstOrder() == 0) {
                batch = batch.ordered(nextOrder);
                nextOrder = Math.addExact(batch.lastOrder(), 1);
            }
            var outcome = writeBatch(batch);
            written += outcome.written();
            try { journal.remove(batch.id()); journalBatches.remove(batch.id()); pendingJournal = journalBatches.size(); completedBatches.add(batch.id()); }
            catch (java.io.IOException cleanup) { failed(cleanup); /* Keep the commit marker for idempotent replay. */ }
            if (outcome.rejected() > 0) {
                var invalid = new java.io.IOException(outcome.rejected() + " audit transaction(s) rejected; inspect audit_quarantine");
                failed(invalid); result.completeExceptionally(invalid);
            } else result.complete(null);
        } catch (SQLException storage) {
            failed(storage);
            if (ready) try { journal.save(batch); journalBatches.add(batch.id()); pendingJournal = journalBatches.size(); }
            catch (java.io.IOException spool) { failed(spool); }
            if (attempt < 3 && !closing) {
                retries++;
                // Keep later batches behind this retry. Only the database worker waits, never the game thread.
                try { Thread.sleep(100L << attempt); attempt(batch, result, attempt + 1); }
                catch (InterruptedException stopped) { Thread.currentThread().interrupt(); result.completeExceptionally(storage); }
            } else result.completeExceptionally(storage);
        } catch (Exception failure) { failed(failure); result.completeExceptionally(failure); }
    }
    private record BatchResult(long written, int rejected) {}
    private BatchResult writeBatch(AuditRetryJournal.Batch batch) throws Exception {
            requireReady();
            try (var s = connection.prepareStatement("SELECT written,rejected FROM audit_batches WHERE id=?")) {
                s.setString(1, batch.id().toString()); try (var rows = s.executeQuery()) { if (rows.next()) return new BatchResult(rows.getLong(1), rows.getInt(2)); }
            }
            var copy = batch.records();
            // Identify invalid transactions before inserting, preserving the original record order.
            var groups = new LinkedHashMap<Object, List<AuditRecord>>();
            var rejected = new LinkedHashMap<Object, String>();
            for (int i = 0; i < copy.size(); i++) {
                var r = copy.get(i); Object key = r.transaction().isEmpty() ? i : r.transaction();
                groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(r);
                try { AuditPayload.validate(r.details()); AuditPayload.validate(r.before()); AuditPayload.validate(r.after()); }
                catch (java.io.IOException invalid) { rejected.put(key, invalid.getMessage()); }
            }
            requireReady(); connection.setAutoCommit(false);
            long inserted = 0;
            try (var s = connection.prepareStatement("INSERT INTO audit(time,actor,name,action,dimension,x,y,z,target,details,before,after,tx,payload_format,event_order) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,1,?)")) {
                try (var cleanup = connection.prepareStatement("DELETE FROM audit_batches WHERE id=?")) {
                    for (var id : completedBatches) { cleanup.setString(1, id.toString()); cleanup.addBatch(); } cleanup.executeBatch();
                }
                for (int i = 0; i < copy.size(); i++) {
                    var r = copy.get(i); Object key = r.transaction().isEmpty() ? i : r.transaction();
                    if (rejected.containsKey(key)) continue;
                    s.setLong(1,r.time()); s.setString(2,r.actor()); s.setString(3,r.name()); s.setString(4,r.action()); s.setString(5,r.dimension());
                    s.setInt(6,r.x()); s.setInt(7,r.y()); s.setInt(8,r.z()); s.setString(9,r.target()); s.setBytes(10,AuditPayload.encode(r.details()));
                    s.setBytes(11,AuditPayload.encode(r.before())); s.setBytes(12,AuditPayload.encode(r.after())); s.setString(13,r.transaction()); s.setLong(14,batch.firstOrder()+i); s.executeUpdate(); inserted++;
                }
                for (var rejection : rejected.entrySet()) quarantine(groups.get(rejection.getKey()), rejection.getValue());
                for (var admission : batch.admissions()) quarantineMetadata(admission.transaction(), admission.records(), admission.reason(), null);
                try (var marker = connection.prepareStatement("INSERT INTO audit_batches VALUES(?,?,?,?)")) {
                    marker.setString(1, batch.id().toString()); marker.setLong(2, System.currentTimeMillis()); marker.setLong(3, inserted);
                    marker.setInt(4, rejected.size() + batch.admissions().size()); marker.executeUpdate();
                }
                connection.commit(); completedBatches.clear();
                try (var count = connection.createStatement(); var rows = count.executeQuery("SELECT count(*) FROM audit_quarantine WHERE ack_time=0")) { rows.next(); quarantined = rows.getLong(1); }
            } catch (Exception failure) { connection.rollback(); throw failure; }
            finally { connection.setAutoCommit(true); }
            return new BatchResult(inserted, rejected.size() + batch.admissions().size());
    }
    private boolean quarantine(List<AuditRecord> records, String reason) throws SQLException {
        byte[] payload = null;
        try { payload = AuditQuarantine.encode(records); }
        catch (java.io.IOException oversized) { reason += "; " + oversized.getMessage(); }
        return quarantineMetadata(records.getFirst().transaction(), records.size(), reason, payload);
    }
    private boolean quarantineMetadata(String transaction, int records, String reason, byte[] payload) throws SQLException {
        long count, bytes;
        try (var s = connection.createStatement(); var rows = s.executeQuery("SELECT count(*),coalesce(sum(length(payload)),0) FROM audit_quarantine")) {
            rows.next(); count = rows.getLong(1); bytes = rows.getLong(2);
        }
        if (count >= AuditQuarantine.MAX_ENTRIES) {
            LogUtils.getLogger().error("Audit quarantine is full; rejected transaction {} ({} records) cannot be retained", transaction, records); return false;
        }
        if (payload != null && payload.length > AuditQuarantine.MAX_TOTAL_BYTES - bytes) { payload = null; reason += "; quarantine byte budget full; payload omitted"; }
        try (var s = connection.prepareStatement("INSERT INTO audit_quarantine(time,tx,records,reason,payload) VALUES(?,?,?,?,?)")) {
            s.setLong(1, System.currentTimeMillis()); s.setString(2, transaction); s.setInt(3, records);
            s.setString(4, reason); s.setBytes(5, payload); s.executeUpdate();
        }
        LogUtils.getLogger().error("Audit transaction {} quarantined ({} records): {}", transaction, records, reason);
        return true;
    }
    private void recoverJournal() {
        try {
            var files = journal.files(); pendingJournal = files.size();
            if (files.size() > AuditRetryJournal.MAX_FILES) throw new java.io.IOException("Too many retry journal files; manual review required");
            long total = 0; for (var file : files) total += Files.size(file);
            if (total > AuditRetryJournal.MAX_BYTES) throw new java.io.IOException("Retry journal exceeds byte budget; manual review required");
            // Preserve all markers when any journal is unreadable; never make a later replay duplicate data.
            record Pending(Path file, long order, long modified) {}
            var batches = new ArrayList<Pending>();
            for (var file : files) {
                var batch = journal.load(file);
                batches.add(new Pending(file, batch.firstOrder(), Files.getLastModifiedTime(file).toMillis()));
                journalBatches.add(batch.id());
                if (batch.firstOrder() > 0) nextOrder = Math.max(nextOrder, Math.addExact(batch.lastOrder(), 1));
            }
            // Version 1 journals have no sequence; retain their file chronology as a best-effort fallback.
            batches.sort(Comparator.comparingLong(Pending::order).thenComparingLong(Pending::modified).thenComparing(p -> p.file().toString()));
            try (var s = connection.createStatement(); var rows = s.executeQuery("SELECT id FROM audit_batches")) {
                while (rows.next()) { UUID id = UUID.fromString(rows.getString(1)); if (!journalBatches.contains(id)) completedBatches.add(id); }
            }
            var recovering = new ArrayList<CompletableFuture<Void>>();
            for (var pending : batches) {
                var batch = journal.load(pending.file());
                long bytes = batch.records().stream().mapToLong(AuditStore::estimate).sum();
                if (!reserve(bytes)) { recovering.add(CompletableFuture.failedFuture(bufferFull())); continue; }
                var result = new CompletableFuture<Void>();
                // Initialization already owns the worker: drain serially without filling its queue or
                // reserving every journal payload at once. Only bounded metadata survives each replay.
                try { attempt(batch, result, 0); }
                finally { release(bytes); }
                recovering.add(result);
            }
            CompletableFuture.allOf(recovering.toArray(CompletableFuture[]::new)).whenComplete((ignored, failure) -> { if (failure == null) recovery.complete(null); else recovery.completeExceptionally(failure); });
        } catch (Exception failure) { failed(failure); recovery.completeExceptionally(failure); }
    }
    public CompletableFuture<Void> recoveryFinished() { return recovery; }
    public record QuarantineEntry(long id, long time, String transaction, int records, String reason, int bytes, long acknowledged, String actor, String review) {}
    public record QuarantineExport(String filename, String sha256, boolean payload) {}
    public CompletableFuture<List<QuarantineEntry>> listQuarantine(int page, boolean includeAcknowledged) {
        return submit(() -> {
            requireReady(); if (page < 1 || page > 1000000) throw new InvalidRequest("Invalid quarantine page");
            try (var s = connection.prepareStatement("SELECT id,time,tx,records,reason,coalesce(length(payload),0),ack_time,ack_actor,ack_reason FROM audit_quarantine " + (includeAcknowledged ? "" : "WHERE ack_time=0 ") + "ORDER BY id DESC LIMIT 9 OFFSET ?")) {
                s.setLong(1, (page - 1L) * 8);
                try (var rows = s.executeQuery()) {
                    var result = new ArrayList<QuarantineEntry>();
                    while (rows.next()) result.add(new QuarantineEntry(rows.getLong(1), rows.getLong(2), rows.getString(3), rows.getInt(4), rows.getString(5), rows.getInt(6), rows.getLong(7), rows.getString(8), rows.getString(9)));
                    return List.copyOf(result);
                }
            }
        });
    }
    public CompletableFuture<QuarantineExport> exportQuarantine(long id, Callable<Boolean> authorized) {
        return submit(() -> {
            requireReady(); if (!authorized.call()) throw new SecurityException("Export permission or connection changed");
            byte[] payload; var metadata = new com.google.gson.JsonObject();
            try (var s = connection.prepareStatement("SELECT * FROM audit_quarantine WHERE id=?")) {
                s.setLong(1, id); try (var rows = s.executeQuery()) {
                    if (!rows.next()) throw new InvalidRequest("Unknown quarantine ID");
                    metadata.addProperty("id", id); metadata.addProperty("time", rows.getLong("time")); metadata.addProperty("transaction", rows.getString("tx"));
                    metadata.addProperty("records", rows.getInt("records")); metadata.addProperty("reason", rows.getString("reason"));
                    metadata.addProperty("acknowledged", rows.getLong("ack_time")); metadata.addProperty("reviewer", rows.getString("ack_actor")); metadata.addProperty("review", rows.getString("ack_reason"));
                    payload = rows.getBytes("payload"); metadata.addProperty("payloadPresent", payload != null); metadata.addProperty("payloadFormat", "AuditQuarantine UTF-16 v1");
                }
            }
            Files.createDirectories(exportDirectory);
            long total = 0, count = 0;
            try (var files = Files.list(exportDirectory)) { for (var file : files.toList()) if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) { total += Files.size(file); count++; } }
            if (count >= 128 || total + (payload == null ? 0 : payload.length) + 8192 > 64L * 1024 * 1024) throw new java.io.IOException("Audit export directory budget full; archive existing exports first");
            Path temporary = Files.createTempFile(exportDirectory, "quarantine-", ".tmp");
            String filename = "quarantine-" + id + "-" + UUID.randomUUID() + ".zip";
            try {
                try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(temporary))) {
                    zip.putNextEntry(new java.util.zip.ZipEntry("metadata.json")); zip.write(new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(metadata).getBytes(java.nio.charset.StandardCharsets.UTF_8)); zip.closeEntry();
                    if (payload != null) { zip.putNextEntry(new java.util.zip.ZipEntry("payload.cseq")); zip.write(payload); zip.closeEntry(); }
                }
                if (!authorized.call()) throw new SecurityException("Export permission or connection changed");
                String digest = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(temporary)));
                Files.move(temporary, exportDirectory.resolve(filename), StandardCopyOption.ATOMIC_MOVE);
                return new QuarantineExport(filename, digest, payload != null);
            } finally { Files.deleteIfExists(temporary); }
        });
    }
    public CompletableFuture<Boolean> acknowledgeQuarantine(long id, String actor, String reason, Callable<Boolean> authorized) {
        return submit(() -> {
            requireReady(); if (reason.isBlank() || reason.length() > 256) throw new InvalidRequest("Review reason must be 1-256 characters");
            if (!authorized.call()) return false;
            try (var s = connection.prepareStatement("UPDATE audit_quarantine SET ack_time=?,ack_actor=?,ack_reason=? WHERE id=? AND ack_time=0")) {
                s.setLong(1, System.currentTimeMillis()); s.setString(2, actor); s.setString(3, reason); s.setLong(4, id);
                if (s.executeUpdate() == 0) return false;
            }
            try (var s = connection.createStatement(); var rows = s.executeQuery("SELECT count(*) FROM audit_quarantine WHERE ack_time=0")) { rows.next(); quarantined = rows.getLong(1); }
            LogUtils.getLogger().info("Audit quarantine #{} acknowledged by {}", id, actor); return true;
        });
    }
    public CompletableFuture<List<AuditRecord>> query(AuditQuery q) {
        return submit(() -> {
            requireReady(); var sql = new StringBuilder("SELECT * FROM audit WHERE time>=?");
            var args = new ArrayList<Object>(); args.add(q.since());
            if (q.actor()!=null) { sql.append(" AND (actor=? OR name=? COLLATE NOCASE)"); args.add(q.actor()); args.add(q.actor()); }
            equal(sql,args,"action",q.action()); equal(sql,args,"dimension",q.dimension());
            equal(sql,args,"x",q.x()); equal(sql,args,"y",q.y()); equal(sql,args,"z",q.z()); equal(sql,args,"tx",q.transaction());
            if (q.chunkX()!=null && q.chunkZ()!=null) {
                sql.append(" AND x BETWEEN ? AND ? AND z BETWEEN ? AND ?");
                args.add(q.chunkX()*16); args.add(q.chunkX()*16+15); args.add(q.chunkZ()*16); args.add(q.chunkZ()*16+15);
            }
            // Replayed batches receive new IDs; persist the original order for equal-time events too.
            sql.append(" ORDER BY time DESC,event_order DESC,id DESC LIMIT ? OFFSET ?"); args.add(q.limit()); args.add(q.offset());
            try (var s=connection.prepareStatement(sql.toString())) {
                for(int i=0;i<args.size();i++) s.setObject(i+1,args.get(i));
                try(var rows=s.executeQuery()) { var result=new ArrayList<AuditRecord>(); while(rows.next()) result.add(read(rows)); return List.copyOf(result); }
            }
        });
    }
    public CompletableFuture<AuditRecord> get(long id) {
        return submit(() -> { requireReady(); try(var s=connection.prepareStatement("SELECT * FROM audit WHERE id=?")) {
            s.setLong(1,id); try(var r=s.executeQuery()) { return r.next()?read(r):null; }
        }});
    }
    private static AuditRecord read(ResultSet r) throws SQLException, java.io.IOException {
        return new AuditRecord(r.getLong("id"),r.getLong("time"),r.getString("actor"),r.getString("name"),r.getString("action"),
                r.getString("dimension"),r.getInt("x"),r.getInt("y"),r.getInt("z"),r.getString("target"),payload(r,"details"),payload(r,"before"),payload(r,"after"),r.getString("tx"));
    }
    private static String payload(ResultSet row, String column) throws SQLException, java.io.IOException {
        return switch (row.getInt("payload_format")) {
            case 0 -> row.getString(column);
            case 1 -> AuditPayload.decode(row.getBytes(column));
            default -> throw new java.io.IOException("Unsupported audit payload format");
        };
    }
    private void scheduleMigration() {
        if (worker.isShutdown()) { migration.complete(null); return; }
        try { worker.execute(this::migrateBatch); }
        catch (RejectedExecutionException busy) { migration.complete(null); /* Next restart resumes remaining legacy rows. */ }
    }
    private void migrateBatch() {
        try {
            var rows = new ArrayList<Long>();
            try (var s = connection.prepareStatement("SELECT id FROM audit WHERE payload_format=0 AND id>? ORDER BY id LIMIT 16")) {
                s.setLong(1, migrationCursor); try (var result = s.executeQuery()) { while (result.next()) rows.add(result.getLong(1)); }
            }
            if (rows.isEmpty()) { migrationComplete = true; migration.complete(null); return; }
            // Build at most one row's compressed payloads at a time; every following batch yields to queued gameplay writes/queries.
            connection.setAutoCommit(false);
            try (var s = connection.prepareStatement("UPDATE audit SET details=?,before=?,after=?,payload_format=1 WHERE id=? AND payload_format=0")) {
                for (long id : rows) {
                    migrationCursor = id; AuditRecord row;
                    try (var fetch = connection.prepareStatement("SELECT * FROM audit WHERE id=?")) {
                        fetch.setLong(1,id); try (var result=fetch.executeQuery()) { if(!result.next())continue;row=read(result); }
                    }
                    try { s.setBytes(1, AuditPayload.encode(row.details())); s.setBytes(2, AuditPayload.encode(row.before())); s.setBytes(3, AuditPayload.encode(row.after())); }
                    catch (java.io.IOException oversized) { migrationSkipped++; LogUtils.getLogger().warn("Audit compression left legacy record #{} unchanged: {}", row.id(), oversized.getMessage()); continue; }
                    s.setLong(4, row.id()); migrated += s.executeUpdate();
                }
                connection.commit();
            } catch (Exception failure) { connection.rollback(); throw failure; }
            finally { connection.setAutoCommit(true); }
            scheduleMigration();
        } catch (Exception failure) { failed(failure); migration.completeExceptionally(failure); }
    }
    public CompletableFuture<Void> migrationFinished() { return migration; }
    public String compressionStatus() { return "Immediate lossless payload compression; legacy conversion " + (migrationComplete ? "finished" : "pending") + " (" + migrated + " converted, " + migrationSkipped + " skipped)"; }

    public record PurgePreview(long cutoff, long maxId, long records, long protectedRecords) {}
    public record PurgeResult(boolean applied, long removed, String message) {}
    // Do not split a shared transaction/recovery batch at the cutoff or across the preview's ID boundary.
    private static final String ELIGIBLE = "a.time<? AND a.id<=? AND (a.tx='' OR NOT EXISTS (SELECT 1 FROM audit newer WHERE newer.tx=a.tx AND (newer.time>=? OR newer.id>?)))";
    private long eligibleCount(long cutoff, long maxId) throws SQLException {
        try (var s = connection.prepareStatement("SELECT count(*) FROM audit a WHERE " + ELIGIBLE)) {
            bindCutoff(s, cutoff, maxId); try (var rows = s.executeQuery()) { rows.next(); return rows.getLong(1); }
        }
    }
    private static void bindCutoff(PreparedStatement s, long cutoff, long maxId) throws SQLException { s.setLong(1, cutoff); s.setLong(2, maxId); s.setLong(3, cutoff); s.setLong(4, maxId); }
    public CompletableFuture<PurgePreview> previewPurge(long cutoff) {
        return submit(() -> {
            requireReady(); long maxId, old;
            try (var s = connection.createStatement(); var rows = s.executeQuery("SELECT coalesce(max(id),0) FROM audit")) { rows.next(); maxId = rows.getLong(1); }
            try (var s = connection.prepareStatement("SELECT count(*) FROM audit WHERE time<? AND id<=?")) {
                s.setLong(1, cutoff); s.setLong(2, maxId); try (var rows = s.executeQuery()) { rows.next(); old = rows.getLong(1); }
            }
            long count = eligibleCount(cutoff, maxId); return new PurgePreview(cutoff, maxId, count, old - count);
        });
    }
    public CompletableFuture<PurgeResult> purge(PurgePreview preview, String actor, String name, Callable<Boolean> authorized) {
        return submit(() -> {
            requireReady();
            if (pendingJournal > 0) return new PurgeResult(false, 0, "Pending retry journals must be recovered before purging; otherwise replay could restore deleted history.");
            if (!authorized.call()) return new PurgeResult(false, 0, "Permission, connection or preview changed; nothing was deleted.");
            connection.setAutoCommit(false);
            try {
                long count = eligibleCount(preview.cutoff(), preview.maxId());
                if (count != preview.records()) { connection.rollback(); return new PurgeResult(false, 0, "Selected history changed; request a new purge preview."); }
                try (var s = connection.prepareStatement("DELETE FROM audit WHERE id IN (SELECT a.id FROM audit a WHERE " + ELIGIBLE + ")")) { bindCutoff(s, preview.cutoff(), preview.maxId()); s.executeUpdate(); }
                try (var s = connection.prepareStatement("INSERT INTO audit_purges(time,actor,name,cutoff,max_id,removed) VALUES(?,?,?,?,?,?)")) {
                    s.setLong(1, System.currentTimeMillis()); s.setString(2, actor); s.setString(3, name); s.setLong(4, preview.cutoff()); s.setLong(5, preview.maxId()); s.setLong(6, count); s.executeUpdate();
                }
                connection.commit();
                try (var reclaim=connection.createStatement()) { reclaim.execute("PRAGMA incremental_vacuum(256)"); }
                catch (SQLException maintenance) { LogUtils.getLogger().warn("Audit purge committed, but incremental page reclamation failed",maintenance); }
                LogUtils.getLogger().warn("CrimeAudit purge by {} ({}): {} records removed before {} UTC", name, actor, count, java.time.Instant.ofEpochMilli(preview.cutoff()));
                return new PurgeResult(true, count, "Purge complete. Deleted history cannot be restored through audit commands.");
            } catch (Exception failure) { connection.rollback(); throw failure; }
            finally { connection.setAutoCommit(true); }
        });
    }
    private static void equal(StringBuilder sql,List<Object> args,String column,Object value) {
        if(value!=null) { sql.append(" AND ").append(column).append("=?"); args.add(value); }
    }
    /** A caller/input mistake (bad ID, page, reason): reported to the caller, not counted as a storage failure. */
    static final class InvalidRequest extends IllegalArgumentException { InvalidRequest(String message) { super(message); } }
    private void requireReady() throws SQLException { if(!ready) throw new SQLException("Audit database unavailable: "+error); }
    private <T> CompletableFuture<T> submit(Callable<T> task) {
        var future=new CompletableFuture<T>();
        try { worker.execute(() -> { try { future.complete(task.call()); } catch(InvalidRequest invalidRequest) { future.completeExceptionally(invalidRequest); } catch(Exception failure) { failed(failure); future.completeExceptionally(failure); }}); }
        catch(RejectedExecutionException failure) { failed(failure); future.completeExceptionally(failure); }
        return future;
    }
    private void failed(Exception failure) {
        error=failure.toString(); long count=failures.incrementAndGet();
        if(count==1 || count%100==0) LogUtils.getLogger().error("CrimeAudit persistence failure; audit coverage is incomplete",failure);
    }
    public String status() { return "Database="+(ready?"ready":"unavailable")+", written="+written+", queued="+worker.getQueue().size()+", buffered="+bufferedBytes.get()/1024+" KiB / "+bufferLimit/1024+" KiB, quarantined="+quarantined+", retry journal="+pendingJournal+", retries="+retries+", failures="+failures+(error.isEmpty()?"":", last error="+error); }
    public record Statistics(boolean ready,long written,int queued,long failures,String lastError,long bufferedBytes,long bufferLimit,long quarantined,int pendingJournal,long retries) {}
    public Statistics statistics() { return new Statistics(ready,written,worker.getQueue().size(),failures.get(),error,bufferedBytes.get(),bufferLimit,quarantined,pendingJournal,retries); }
    public boolean healthy() { return ready && failures.get()==0 && quarantined==0 && pendingJournal==0; }
    @Override public void close() {
        closing = true;
        try {
            CompletableFuture.allOf(pendingWrites.toArray(CompletableFuture[]::new)).handle((ignored, failure) -> null).get(25, TimeUnit.SECONDS);
        } catch (Exception failure) { LogUtils.getLogger().warn("Audit writes still pending at shutdown; inspect retry journal", failure); }
        worker.shutdown();
        try {
            if(!worker.awaitTermination(30,TimeUnit.SECONDS)) { LogUtils.getLogger().error("CrimeAudit shutdown timed out; pending records may be lost"); return; }
            if(connection!=null) connection.close();
        } catch(InterruptedException failure) { Thread.currentThread().interrupt(); } catch(SQLException failure) { failed(failure); }
    }
}
