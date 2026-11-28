package uk.co.crimecraft.crimeserveressentials.module.audit;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Worker-owned failed-write journal. Never silently evicts a pending batch. */
final class AuditRetryJournal {
    static final int MAX_BYTES = 64 * 1024 * 1024, MAX_FILES = 128;
    record Batch(UUID id, long firstOrder, List<AuditRecord> records, List<AuditStore.AdmissionFailure> admissions) {
        Batch(UUID id, List<AuditRecord> records, List<AuditStore.AdmissionFailure> admissions) { this(id, 0, records, admissions); }
        long lastOrder() { return Math.addExact(firstOrder, Math.max(1, records.size()) - 1L); }
        Batch ordered(long order) { return new Batch(id, order, records, admissions); }
    }
    private final Path directory;
    AuditRetryJournal(Path directory) { this.directory = directory; }
    Path path(UUID id) { return directory.resolve(id + ".pending"); }
    List<Path> files() throws IOException {
        if (!Files.exists(directory)) return List.of();
        try (var files = Files.list(directory)) { return files.filter(p -> p.getFileName().toString().endsWith(".pending")).sorted().limit(MAX_FILES + 1L).toList(); }
    }
    void save(Batch batch) throws IOException {
        Files.createDirectories(directory);
        if (Files.exists(path(batch.id()))) return;
        var existing = files(); long used = 0;
        for (var file : existing) used += Files.size(file);
        if (existing.size() >= MAX_FILES) throw new IOException("Audit retry journal file budget full");
        if (batch.firstOrder() == 0) {
            long order = 1;
            for (var file : existing) order = Math.max(order, Math.addExact(load(file).lastOrder(), 1));
            batch = batch.ordered(order);
        }
        byte[] records = AuditQuarantine.encode(batch.records(), MAX_BYTES);
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeInt(2); out.writeUTF(batch.id().toString()); out.writeLong(batch.firstOrder()); out.writeInt(records.length); out.write(records);
            out.writeInt(batch.admissions().size());
            for (var failure : batch.admissions()) { out.writeUTF(failure.transaction()); out.writeInt(failure.records()); out.writeUTF(failure.reason()); }
        }
        byte[] body = bytes.toByteArray(), digest = digest(body);
        if (body.length + digest.length > MAX_BYTES - used) throw new IOException("Audit retry journal byte budget full");
        Path temporary = Files.createTempFile(directory, "batch-", ".tmp");
        try {
            try (var channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                var data = java.nio.ByteBuffer.wrap(body); while (data.hasRemaining()) channel.write(data);
                data = java.nio.ByteBuffer.wrap(digest); while (data.hasRemaining()) channel.write(data); channel.force(true);
            }
            Files.move(temporary, path(batch.id()), StandardCopyOption.ATOMIC_MOVE);
        } finally { Files.deleteIfExists(temporary); }
    }
    Batch load(Path file) throws IOException {
        if (!file.normalize().getParent().equals(directory.normalize()) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > MAX_BYTES)
            throw new IOException("Unsupported retry journal file");
        byte[] data = Files.readAllBytes(file);
        if (data.length < 32) throw new IOException("Truncated retry journal");
        byte[] body = Arrays.copyOf(data, data.length - 32);
        if (!MessageDigest.isEqual(digest(body), Arrays.copyOfRange(data, body.length, data.length))) throw new IOException("Retry journal checksum mismatch");
        try (var in = new DataInputStream(new ByteArrayInputStream(body))) {
            int version = in.readInt();
            if (version != 1 && version != 2) throw new IOException("Unsupported retry journal version");
            UUID id;
            try { id = UUID.fromString(in.readUTF()); } catch (IllegalArgumentException invalid) { throw new IOException("Invalid retry batch ID", invalid); }
            if (!path(id).getFileName().equals(file.getFileName())) throw new IOException("Retry journal identity mismatch");
            long order = version == 2 ? in.readLong() : 0;
            if (version == 2 && order < 1) throw new IOException("Invalid retry event order");
            int size = in.readInt(); if (size < 0 || size > in.available()) throw new IOException("Invalid retry payload size");
            var records = AuditQuarantine.decode(in.readNBytes(size), MAX_BYTES);
            int count = in.readInt(); if (count < 0 || count > 1024) throw new IOException("Invalid retry admission count");
            var failures = new ArrayList<AuditStore.AdmissionFailure>();
            for (int i = 0; i < count; i++) failures.add(new AuditStore.AdmissionFailure(in.readUTF(), in.readInt(), in.readUTF()));
            if (in.available() != 0) throw new IOException("Trailing retry journal data");
            var batch = new Batch(id, order, records, List.copyOf(failures));
            try { batch.lastOrder(); } catch (ArithmeticException overflow) { throw new IOException("Invalid retry event range", overflow); }
            return batch;
        }
    }
    void remove(UUID id) throws IOException { Files.deleteIfExists(path(id)); }
    private static byte[] digest(byte[] bytes) { try { return MessageDigest.getInstance("SHA-256").digest(bytes); } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); } }
}
