package uk.co.crimecraft.crimeserveressentials.assets;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;

/** No remote path can escape assets; reject links/junctions rather than follow them. */
final class AssetPaths {
    private AssetPaths() {}
    static void check(Path root, Path path) throws IOException {
        path = path.toAbsolutePath().normalize();
        if (!path.startsWith(root)) throw new IOException("Asset path escapes the game directory");
        var current = root;
        for (var part : root.relativize(path)) {
            current = current.resolve(part);
            if (Files.isSymbolicLink(current)) throw new IOException("Linked asset path is not supported: " + current);
            if (Files.exists(current, LinkOption.NOFOLLOW_LINKS) && !current.toRealPath().equals(current))
                throw new IOException("Redirected asset path is not supported: " + current);
        }
    }
    static Path directory(Path root, String relative) throws IOException {
        var path = root.resolve(relative).normalize(); check(root, path); return path;
    }
    static Path asset(Path root, String relative) throws IOException {
        AssetManifest.validatePath(relative); return directory(root, "kubejs/assets/" + relative);
    }
    static void mkdir(Path root, Path directory) throws IOException { check(root, directory); Files.createDirectories(directory); check(root, directory); }
    static void atomicWrite(Path root, Path target, byte[] bytes) throws IOException {
        check(root, target); mkdir(root, target.getParent());
        var temp = target.resolveSibling("." + target.getFileName() + ".cse-" + java.util.UUID.randomUUID());
        try {
            try (var channel = FileChannel.open(temp, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                var buffer = ByteBuffer.wrap(bytes); while (buffer.hasRemaining()) channel.write(buffer); channel.force(true);
            }
            check(root, target);
            try { Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException unsupported) { throw new IOException("Asset filesystem must support atomic file replacement", unsupported); }
        } finally { Files.deleteIfExists(temp); }
    }
    static byte[] read(Path root, Path file, int limit) throws IOException {
        check(root, file);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > limit) throw new IOException("Invalid or oversized asset/state file: " + file);
        try (var in = Files.newInputStream(file)) {
            byte[] bytes = in.readNBytes(limit + 1);
            if (bytes.length > limit) throw new IOException("File grew beyond asset limit: " + file);
            return bytes;
        }
    }
    static String hashIfPresent(Path root, Path file) throws IOException {
        check(root, file);
        return Files.exists(file, LinkOption.NOFOLLOW_LINKS) ? AssetManifest.hash(read(root, file, AssetManifest.MAX_FILE)) : null;
    }
}
