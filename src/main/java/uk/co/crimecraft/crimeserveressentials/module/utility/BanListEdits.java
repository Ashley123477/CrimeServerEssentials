package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import net.minecraft.server.players.StoredUserEntry;
import net.minecraft.server.players.StoredUserList;
import uk.co.crimecraft.crimeserveressentials.mixin.StoredUserEntryAccessor;

/** One server-thread ban edit: suppress implicit saves, persist atomically, restore memory on failure. */
public final class BanListEdits {
    private static final ThreadLocal<Edit> ACTIVE = new ThreadLocal<>();
    private static final class Edit {
        final StoredUserList<?, ?> list;
        boolean persisting;
        Edit(StoredUserList<?, ?> list) { this.list = list; }
    }
    private BanListEdits() {}

    public static <K, V extends StoredUserEntry<K>> void replace(StoredUserList<K, V> list, K key, V replacement) throws IOException {
        if (ACTIVE.get() != null) throw new IOException("A ban-list edit is already in progress");
        V before = list.get(key);
        var edit = new Edit(list);
        ACTIVE.set(edit);
        try {
            if (replacement == null) list.remove(key); else list.add(replacement);
            edit.persisting = true;
            list.save();
        } catch (IOException | RuntimeException failure) {
            edit.persisting = false;
            try { if (before == null) list.remove(key); else list.add(before); }
            catch (RuntimeException rollback) { failure.addSuppressed(rollback); }
            throw failure;
        } finally { ACTIVE.remove(); }
    }

    /** Only intercept saves belonging to an active CSE edit; ordinary vanilla saves keep their rules. */
    public static boolean save(StoredUserList<?, ?> list) throws IOException {
        var edit = ACTIVE.get();
        if (edit == null || edit.list != list) return false;
        if (!edit.persisting) return true;
        var entries = new JsonArray();
        for (var entry : list.getEntries()) {
            var json = new JsonObject();
            ((StoredUserEntryAccessor) entry).cse$serialize(json);
            entries.add(json);
        }
        var file = list.getFile().toPath().toAbsolutePath();
        var temporary = Files.createTempFile(file.getParent(), "cse-ban-list-", ".json");
        try {
            Files.writeString(temporary, new GsonBuilder().setPrettyPrinting().create().toJson(entries), StandardCharsets.UTF_8);
            try (var channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) { channel.force(true); }
            // Fail closed if atomic replacement is unavailable. The existing file remains intact.
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            // A cleanup failure must not turn a committed edit into a reported failure/rollback.
            try { Files.deleteIfExists(temporary); }
            catch (IOException cleanup) { com.mojang.logging.LogUtils.getLogger().warn("Could not remove ban-list temporary file {}", temporary, cleanup); }
        }
        return true;
    }
}
