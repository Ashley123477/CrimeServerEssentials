package uk.co.crimecraft.crimeserveressentials.module.audit;

import java.io.*;
import java.util.*;

/** Bounded recovery evidence; UTF-16 code units preserve even malformed surrogate strings. */
final class AuditQuarantine {
    static final int MAX_ENTRY_BYTES = 8 * 1024 * 1024;
    static final long MAX_TOTAL_BYTES = 64L * 1024 * 1024;
    static final int MAX_ENTRIES = 1000;
    private AuditQuarantine() {}
    static byte[] encode(List<AuditRecord> records) throws IOException {
        return encode(records, MAX_ENTRY_BYTES);
    }
    static byte[] encode(List<AuditRecord> records, int limit) throws IOException {
        long size = 8;
        for (var row : records) size += AuditStore.estimate(row);
        if (size > limit) throw new IOException("Transaction exceeds binary evidence limit; payload omitted");
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeInt(1); out.writeInt(records.size());
            for (var r : records) {
                out.writeLong(r.id()); out.writeLong(r.time()); out.writeInt(r.x()); out.writeInt(r.y()); out.writeInt(r.z());
                for (String value : List.of(r.actor(), r.name(), r.action(), r.dimension(), r.target(), r.details(), r.before(), r.after(), r.transaction())) {
                    out.writeInt(value.length()); out.writeChars(value);
                }
            }
        }
        return bytes.toByteArray();
    }
    static List<AuditRecord> decode(byte[] bytes) throws IOException {
        return decode(bytes, MAX_ENTRY_BYTES);
    }
    static List<AuditRecord> decode(byte[] bytes, int limit) throws IOException {
        if (bytes.length > limit) throw new IOException("Oversized evidence entry");
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (in.readInt() != 1) throw new IOException("Unknown quarantine format");
            int count = in.readInt();
            if (count < 0 || count > bytes.length / 64) throw new IOException("Invalid quarantine count");
            var result = new ArrayList<AuditRecord>();
            for (int i = 0; i < count; i++) {
                long id = in.readLong(), time = in.readLong(); int x = in.readInt(), y = in.readInt(), z = in.readInt();
                String[] values = new String[9];
                for (int j = 0; j < values.length; j++) {
                    int length = in.readInt();
                    if (length < 0 || length > in.available() / 2) throw new IOException("Invalid quarantine string");
                    var value = new StringBuilder(length);
                    for (int k = 0; k < length; k++) value.append(in.readChar());
                    values[j] = value.toString();
                }
                result.add(new AuditRecord(id, time, values[0], values[1], values[2], values[3], x, y, z, values[4], values[5], values[6], values[7], values[8]));
            }
            if (in.available() != 0) throw new IOException("Trailing quarantine data");
            return List.copyOf(result);
        }
    }
}
