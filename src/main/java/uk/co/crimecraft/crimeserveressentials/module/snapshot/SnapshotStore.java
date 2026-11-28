package uk.co.crimecraft.crimeserveressentials.module.snapshot;

import java.io.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.nbt.*;

/** Single bounded worker: compression, retention and JDBC never run on the game thread. */
public final class SnapshotStore implements AutoCloseable {
    public static final long RETENTION = TimeUnit.DAYS.toMillis(90);
    public static final int MAX_BYTES = 16 * 1024 * 1024;
    public record Header(long id, UUID player, String name, long captured, long checked, String reason, int bytes) {}
    public record Snapshot(Header header, CompoundTag data) {}
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(128), task -> { var t = new Thread(task, "Crime inventory snapshots"); t.setDaemon(true); return t; });
    private Connection connection;
    private volatile String error = "";
    private volatile boolean ready;
    private final java.util.concurrent.atomic.AtomicLong failures = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong pendingBytes = new java.util.concurrent.atomic.AtomicLong();

    public SnapshotStore(Path file) {
        submit(() -> {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Class.forName("org.sqlite.JDBC");
            connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
            try (var s = connection.createStatement()) {
                s.execute("PRAGMA auto_vacuum=INCREMENTAL");
                s.execute("PRAGMA journal_mode=WAL"); s.execute("PRAGMA synchronous=FULL"); s.execute("PRAGMA busy_timeout=5000");
                s.execute("CREATE TABLE IF NOT EXISTS snapshots(id INTEGER PRIMARY KEY AUTOINCREMENT, player TEXT NOT NULL, name TEXT NOT NULL, captured INTEGER NOT NULL, checked INTEGER NOT NULL, reason TEXT NOT NULL, payload BLOB NOT NULL)");
                s.execute("CREATE INDEX IF NOT EXISTS snapshot_player ON snapshots(player,id)");
                s.execute("CREATE INDEX IF NOT EXISTS snapshot_retention ON snapshots(checked)");
                s.execute("CREATE TABLE IF NOT EXISTS snapshot_actions(id INTEGER PRIMARY KEY AUTOINCREMENT, time INTEGER NOT NULL, staff TEXT NOT NULL, recipient TEXT NOT NULL, snapshot INTEGER NOT NULL, backup INTEGER NOT NULL, action TEXT NOT NULL, outcome TEXT NOT NULL)");
                s.execute("CREATE INDEX IF NOT EXISTS snapshot_action_retention ON snapshot_actions(time)");
            }
            ready = true; purgeNow(System.currentTimeMillis()); return null;
        });
    }
    public CompletableFuture<Long> save(UUID player, String name, CompoundTag data, String reason, long now, boolean force) {
        // Caller hands over detached immutable NBT, never live ItemStacks.
        long size = data.sizeInBytes();
        if (size > MAX_BYTES) { var failure = new IOException("Snapshot exceeds 16 MiB decoded allocation limit"); failed(failure); return CompletableFuture.failedFuture(failure); }
        if (pendingBytes.addAndGet(size) > 64L * 1024 * 1024) {
            pendingBytes.addAndGet(-size); var failure = new RejectedExecutionException("Snapshot buffer exceeds 64 MiB"); failed(failure);
            return CompletableFuture.failedFuture(failure);
        }
        CompletableFuture<Long> result = submit(() -> {
            requireReady();
            if (!force) try (var s = connection.prepareStatement("SELECT id,payload FROM snapshots WHERE player=? ORDER BY id DESC LIMIT 1")) {
                s.setString(1, player.toString());
                try (var rows = s.executeQuery()) {
                    if (rows.next() && decode(rows.getBytes("payload")).equals(data)) {
                        long id = rows.getLong("id");
                        try (var update = connection.prepareStatement("UPDATE snapshots SET checked=?,name=? WHERE id=?")) {
                            update.setLong(1, now); update.setString(2, name); update.setLong(3, id); update.executeUpdate();
                        }
                        return id;
                    }
                }
            }
            byte[] bytes = encode(data);
            try (var s = connection.prepareStatement("INSERT INTO snapshots(player,name,captured,checked,reason,payload) VALUES(?,?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS)) {
                s.setString(1, player.toString()); s.setString(2, name); s.setLong(3, now); s.setLong(4, now);
                s.setString(5, reason); s.setBytes(6, bytes); s.executeUpdate();
                try (var rows = s.getGeneratedKeys()) { if (!rows.next()) throw new SQLException("No snapshot ID"); return rows.getLong(1); }
            }
        });
        return result.whenComplete((id, failure) -> pendingBytes.addAndGet(-size));
    }
    public CompletableFuture<List<Header>> list(String player, long start, long end, int page, long now) {
        return submit(() -> {
            requireReady();
            try (var s = connection.prepareStatement("SELECT id,player,name,captured,checked,reason,length(payload) AS bytes FROM snapshots WHERE (player=? OR name=? COLLATE NOCASE) AND checked>=? AND captured<=? ORDER BY id DESC LIMIT 9 OFFSET ?")) {
                s.setString(1, player); s.setString(2, player); s.setLong(3, Math.max(start, now - RETENTION)); s.setLong(4, end); s.setLong(5, (long)(page - 1) * 8);
                try (var rows = s.executeQuery()) { var result = new ArrayList<Header>(); while (rows.next()) result.add(header(rows)); return List.copyOf(result); }
            }
        });
    }
    public CompletableFuture<Snapshot> get(long id, long now) {
        return submit(() -> {
            requireReady();
            try (var s = connection.prepareStatement("SELECT *,length(payload) AS bytes FROM snapshots WHERE id=? AND checked>=?")) {
                s.setLong(1, id); s.setLong(2, now - RETENTION);
                try (var rows = s.executeQuery()) { return rows.next() ? new Snapshot(header(rows), decode(rows.getBytes("payload"))) : null; }
            }
        });
    }
    public CompletableFuture<Void> action(UUID staff, UUID recipient, long snapshot, long backup, String action, String outcome, long now) {
        return submit(() -> {
            requireReady();
            try (var s = connection.prepareStatement("INSERT INTO snapshot_actions(time,staff,recipient,snapshot,backup,action,outcome) VALUES(?,?,?,?,?,?,?)")) {
                s.setLong(1, now); s.setString(2, staff.toString()); s.setString(3, recipient.toString()); s.setLong(4, snapshot);
                s.setLong(5, backup); s.setString(6, action); s.setString(7, outcome); s.executeUpdate(); return null;
            }
        });
    }
    public CompletableFuture<Void> purge(long now) { return submit(() -> { requireReady(); purgeNow(now); return null; }); }
    private void purgeNow(long now) throws SQLException {
        try (var s = connection.prepareStatement("DELETE FROM snapshots WHERE checked<?")) { s.setLong(1, now - RETENTION); s.executeUpdate(); }
        try (var s = connection.prepareStatement("DELETE FROM snapshot_actions WHERE time<?")) { s.setLong(1, now - RETENTION); s.executeUpdate(); }
        try (var s = connection.createStatement()) { s.execute("PRAGMA incremental_vacuum(256)"); }
    }
    private static Header header(ResultSet r) throws SQLException {
        return new Header(r.getLong("id"), UUID.fromString(r.getString("player")), r.getString("name"), r.getLong("captured"), r.getLong("checked"), r.getString("reason"), r.getInt("bytes"));
    }
    public static byte[] encode(CompoundTag data) throws IOException {
        if (data.sizeInBytes() > MAX_BYTES) throw new IOException("Snapshot exceeds 16 MiB decoded allocation limit");
        // Bound uncompressed output as well as the stored blob.
        var bytes = new ByteArrayOutputStream();
        NbtIo.write(data, new DataOutputStream(new FilterOutputStream(bytes) {
            int count;
            @Override public void write(int b) throws IOException { if (++count > MAX_BYTES) throw new IOException("Snapshot exceeds 16 MiB"); out.write(b); }
            @Override public void write(byte[] b, int off, int len) throws IOException { if (len > MAX_BYTES - count) throw new IOException("Snapshot exceeds 16 MiB"); count += len; out.write(b, off, len); }
        }));
        var compressed = new ByteArrayOutputStream();
        try (var gzip = new java.util.zip.GZIPOutputStream(compressed)) { bytes.writeTo(gzip); }
        if (compressed.size() > MAX_BYTES) throw new IOException("Compressed snapshot exceeds 16 MiB");
        byte[] payload = compressed.toByteArray();
        // Minecraft's binary string writer can substitute an empty value for overlong UTF strings.
        // Reject any lossy serialization instead of acknowledging a damaged recovery snapshot.
        if (!decode(payload).equals(data)) throw new IOException("Snapshot cannot be serialized losslessly");
        return payload;
    }
    public static CompoundTag decode(byte[] bytes) throws IOException {
        if (bytes.length > MAX_BYTES) throw new IOException("Oversized snapshot blob");
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.create(MAX_BYTES));
    }
    private void requireReady() throws SQLException { if (!ready) throw new SQLException("Snapshot database unavailable"); }
    private <T> CompletableFuture<T> submit(Callable<T> work) {
        var result = new CompletableFuture<T>();
        try { worker.execute(() -> {
            try { result.complete(work.call()); }
            catch (Exception failure) { failed(failure); result.completeExceptionally(failure); }
        }); } catch (RejectedExecutionException failure) { failed(failure); result.completeExceptionally(failure); }
        return result;
    }
    private void failed(Exception failure) {
        failures.incrementAndGet(); error = failure.getClass().getSimpleName();
        com.mojang.logging.LogUtils.getLogger().error("Inventory snapshot storage failed", failure);
    }
    public record Statistics(boolean ready, int queued, long bufferedBytes, long failures) {}
    public Statistics statistics() { return new Statistics(ready, worker.getQueue().size(), pendingBytes.get(), failures.get()); }
    public String status() { return "Database=" + (ready ? "ready" : "unavailable") + ", queued=" + worker.getQueue().size() + ", buffered=" + pendingBytes.get() / 1024 + " KiB, failures=" + failures.get() + (error.isEmpty() ? "" : ", last error=" + error); }
    @Override public void close() {
        worker.shutdown();
        try {
            if (!worker.awaitTermination(30, TimeUnit.SECONDS)) { com.mojang.logging.LogUtils.getLogger().error("Snapshot shutdown timed out; pending snapshots may be lost"); return; }
            if (connection != null) connection.close();
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        catch (SQLException e) { failed(e); }
    }
}
