package uk.co.crimecraft.crimeserveressentials.module.audit;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

/** Version-one blobs: empty, raw UTF-8 (0), or GZIP UTF-8 (1). Metadata stays indexed. */
final class AuditPayload {
    static final int MAX_BYTES = 64 * 1024 * 1024;
    private AuditPayload() {}
    static void validate(String text) throws IOException {
        long bytes = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (++i >= text.length() || !Character.isLowSurrogate(text.charAt(i))) throw new IOException("Malformed UTF-16 audit payload");
                bytes += 4;
            } else if (Character.isLowSurrogate(c)) throw new IOException("Malformed UTF-16 audit payload");
            else bytes += c < 128 ? 1 : c < 2048 ? 2 : 3;
            if (bytes > MAX_BYTES) throw new IOException("Oversized audit payload");
        }
    }
    static byte[] encode(String text) throws IOException {
        validate(text);
        if (text.isEmpty()) return new byte[0];
        if (text.length() > MAX_BYTES) throw new IOException("Oversized audit payload");
        byte[] raw = text.getBytes(StandardCharsets.UTF_8);
        if (raw.length > MAX_BYTES || !new String(raw, StandardCharsets.UTF_8).equals(text)) throw new IOException("Audit payload cannot be encoded losslessly within 64 MiB");
        var compressed = new ByteArrayOutputStream(); compressed.write(1);
        try (var gzip = new GZIPOutputStream(compressed)) { gzip.write(raw); }
        if (compressed.size() < raw.length + 1) return compressed.toByteArray();
        byte[] result = new byte[raw.length + 1]; System.arraycopy(raw, 0, result, 1, raw.length); return result;
    }
    static String decode(byte[] bytes) throws IOException {
        if (bytes == null) throw new IOException("Missing audit payload");
        if (bytes.length == 0) return "";
        if (bytes.length > MAX_BYTES + 1) throw new IOException("Oversized audit blob");
        byte[] raw;
        if (bytes[0] == 0) raw = java.util.Arrays.copyOfRange(bytes, 1, bytes.length);
        else if (bytes[0] == 1) {
            try (var gzip = new GZIPInputStream(new ByteArrayInputStream(bytes, 1, bytes.length - 1)); var output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int count;
                while ((count = gzip.read(buffer)) != -1) {
                    if (count > MAX_BYTES - output.size()) throw new IOException("Decoded audit payload exceeds 64 MiB");
                    output.write(buffer, 0, count);
                }
                raw = output.toByteArray();
            }
        } else throw new IOException("Unsupported audit payload encoding");
        String text = new String(raw, StandardCharsets.UTF_8);
        if (!java.util.Arrays.equals(raw, text.getBytes(StandardCharsets.UTF_8))) throw new IOException("Invalid UTF-8 audit payload");
        return text;
    }
}
