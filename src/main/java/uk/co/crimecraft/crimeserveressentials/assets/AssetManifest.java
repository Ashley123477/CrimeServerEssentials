package uk.co.crimecraft.crimeserveressentials.assets;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.io.IOException;
import java.security.*;
import java.util.*;

/** Fixed protocol limits are enforced on BOTH endpoints, independently of server configuration. */
public record AssetManifest(List<Entry> entries, String digest, long totalBytes) {
    public static final int MAX_FILES = 4096, MAX_FILE = 16 * 1024 * 1024, MAX_TOTAL = 64 * 1024 * 1024;
    public static final int CHUNK = 32 * 1024, PAGE = 64, MAX_PATH = 512;
    public record Entry(String path, int size, String hash) {
        public Entry {
            validatePath(path);
            if (size < 0 || size > MAX_FILE || !hash.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Invalid asset metadata");
        }
    }
    public AssetManifest {
        entries = List.copyOf(entries);
        if (entries.size() > MAX_FILES) throw new IllegalArgumentException("Too many asset files");
        var paths = new HashSet<String>(); long sum = 0; String previous = "";
        for (var entry : entries) {
            if (!paths.add(entry.path()) || entry.path().compareTo(previous) <= 0) throw new IllegalArgumentException("Assets must be unique and sorted");
            previous = entry.path(); sum += entry.size();
            for(int slash=entry.path().indexOf('/');slash>=0;slash=entry.path().indexOf('/',slash+1))
                if(paths.contains(entry.path().substring(0,slash)))throw new IllegalArgumentException("An asset file cannot also be a directory");
        }
        if (sum != totalBytes || sum > MAX_TOTAL || !fingerprint(entries).equals(digest)) throw new IllegalArgumentException("Asset manifest failed verification");
    }
    public static AssetManifest of(List<Entry> entries) {
        var sorted = entries.stream().sorted(Comparator.comparing(Entry::path)).toList();
        return new AssetManifest(sorted, fingerprint(sorted), sorted.stream().mapToLong(Entry::size).sum());
    }
    public static void validatePath(String path) {
        if (path.length() > MAX_PATH || !path.matches("[a-z0-9_.-]+(?:/[a-z0-9_.-]+)*"))
            throw new IllegalArgumentException("Invalid asset path: " + path);
        for (String part : path.split("/")) {
            String base = part.split("\\.", 2)[0];
            if (part.equals(".") || part.equals("..") || part.endsWith(".") || base.matches("con|prn|aux|nul|com[0-9]|lpt[0-9]"))
                throw new IllegalArgumentException("Unsafe asset path: " + path);
        }
    }
    public static String hash(byte[] bytes) { return HexFormat.of().formatHex(sha().digest(bytes)); }
    static MessageDigest sha() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    static String fingerprint(List<Entry> entries) {
        var digest = sha();
        for (var entry : entries) digest.update((entry.path() + "\0" + entry.size() + "\0" + entry.hash() + "\n").getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest.digest());
    }
    /** Immutable in-memory server snapshot: every transferred byte belongs to the advertised hash. */
    public record Snapshot(AssetManifest manifest, List<byte[]> contents) {}
    public static Snapshot scan(Path gameDirectory) throws IOException {
        var root = gameDirectory.toRealPath(); var assets = AssetPaths.directory(root, "kubejs/assets");
        if (!Files.isDirectory(assets)) throw new IOException("Server kubejs/assets folder is unavailable");
        var entries = new ArrayList<Entry>(); var data = new TreeMap<String, byte[]>(); long sum = 0;
        try (var walk = Files.walk(assets)) {
            var iterator=walk.iterator();int visited=0;
            while(iterator.hasNext()) {
                var file=iterator.next();if(++visited>65536)throw new IOException("Too many asset directory entries");
                AssetPaths.check(root, file);
                boolean hidden=false;for(var part:assets.relativize(file))if(part.toString().startsWith(".")){hidden=true;break;}
                if(hidden)continue;
                if (Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS)) continue;
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Non-regular asset file: " + file);
                if (Files.isHidden(file) || Set.of("thumbs.db", "desktop.ini").contains(file.getFileName().toString())) continue;
                var path = assets.relativize(file).toString().replace('\\', '/'); validatePath(path);
                if (Files.size(file) > MAX_FILE || data.size() >= MAX_FILES) throw new IOException("Asset file/count limit exceeded");
                byte[] bytes = AssetPaths.read(root,file,MAX_FILE);
                if (bytes.length > MAX_FILE || (sum += bytes.length) > MAX_TOTAL) throw new IOException("Asset size limit exceeded");
                data.put(path, bytes);
            }
        }
        data.forEach((path, bytes) -> entries.add(new Entry(path, bytes.length, hash(bytes))));
        return new Snapshot(of(entries), List.copyOf(data.values()));
    }
}
