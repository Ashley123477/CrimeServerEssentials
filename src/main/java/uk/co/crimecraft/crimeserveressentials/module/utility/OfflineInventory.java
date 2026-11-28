package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

/** Existing UUID files only. No fake player, capability initialization or whole-player resave. */
public final class OfflineInventory {
    private final Path file;
    private byte[] expected;
    private CompoundTag data;
    public static final long MAX_BYTES = 16 * 1024 * 1024;
    public OfflineInventory(Path directory, UUID player) throws IOException {
        file = directory.resolve(player + ".dat");
        expected = fingerprint(file);
        data = NbtIo.readCompressed(file, NbtAccounter.create(MAX_BYTES));
        if (data.getInt("DataVersion") != net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion())
            throw new IOException("Saved data needs upgrading. Enable essentials.migratePlayerDataOnStartup and restart, or have the player join once.");
        if (!MessageDigest.isEqual(expected, fingerprint(file))) throw new IOException("Player data changed while opening it; try again.");
    }
    public CompoundTag data() { return data; }
    public void commit() throws IOException {
        if (!MessageDigest.isEqual(expected, fingerprint(file))) throw new IOException("Player data changed externally; editor closed without overwriting it.");
        Path temporary = Files.createTempFile(file.getParent(), "cse-inventory-", ".dat");
        Path backup = Files.createTempFile(file.getParent(), "cse-inventory-backup-", ".dat");
        try {
            NbtIo.writeCompressed(data, temporary);
            byte[] replacement = fingerprint(temporary);
            if (!data.equals(NbtIo.readCompressed(temporary, NbtAccounter.create(MAX_BYTES)))) throw new IOException("Could not verify offline inventory save.");
            Files.copy(file, backup, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            // Validate again after writing; preserve the prior player file as .dat_old.
            if (!MessageDigest.isEqual(expected, fingerprint(file))) throw new IOException("Player data changed externally; try again.");
            Files.move(backup, file.resolveSibling(file.getFileName() + "_old"), java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            // Fail closed on filesystems without atomic replacement. Nothing may throw after this move succeeds.
            Files.move(temporary, file, java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            expected = replacement;
        } finally { cleanup(temporary); cleanup(backup); }
    }
    private static void cleanup(Path temporary) {
        try { Files.deleteIfExists(temporary); }
        catch (IOException failure) { com.mojang.logging.LogUtils.getLogger().warn("Could not remove offline inventory temporary file {}", temporary, failure); }
    }
    private static byte[] fingerprint(Path file) throws IOException {
        if (!Files.isRegularFile(file) || Files.size(file) > MAX_BYTES) throw new IOException("No supported saved player data found.");
        try (var stream = Files.newInputStream(file)) {
            byte[] bytes = stream.readNBytes((int) MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw new IOException("Saved player data is too large.");
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
