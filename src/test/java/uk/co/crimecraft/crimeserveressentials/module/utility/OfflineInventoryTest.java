package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class OfflineInventoryTest {
    @TempDir Path directory;
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); }
    private CompoundTag original() { var data = new CompoundTag(); data.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion()); data.putString("UnrelatedMod", "preserve me"); return data; }
    @Test void atomicSavePreservesOtherDataAndKeepsPreviousVersion() throws Exception {
        UUID player = UUID.randomUUID(); var file = directory.resolve(player + ".dat");
        var data = original(); NbtIo.writeCompressed(data, file);
        var edit = new OfflineInventory(directory, player);
        edit.data().putString("TestInventoryChange", "saved"); edit.commit();
        var saved = NbtIo.readCompressed(file, NbtAccounter.create(OfflineInventory.MAX_BYTES));
        assertEquals("saved", saved.getString("TestInventoryChange")); assertEquals("preserve me", saved.getString("UnrelatedMod"));
        assertEquals(data, NbtIo.readCompressed(directory.resolve(player + ".dat_old"), NbtAccounter.create(OfflineInventory.MAX_BYTES)));
        edit.data().putString("TestInventoryChange", "second"); edit.commit();
        assertEquals("second", NbtIo.readCompressed(file, NbtAccounter.create(OfflineInventory.MAX_BYTES)).getString("TestInventoryChange"));
    }
    @Test void externalChangesAreNeverOverwritten() throws Exception {
        UUID player = UUID.randomUUID(); var file = directory.resolve(player + ".dat");
        NbtIo.writeCompressed(original(), file); var edit = new OfflineInventory(directory, player);
        var external = original(); external.putInt("External", 123); NbtIo.writeCompressed(external, file);
        edit.data().putString("TestInventoryChange", "must not land");
        assertThrows(java.io.IOException.class, edit::commit);
        assertEquals(external, NbtIo.readCompressed(file, NbtAccounter.create(OfflineInventory.MAX_BYTES)));
    }
    @Test void missingOldAndMalformedFilesAreRejectedWithoutCreatingPlayerData() throws Exception {
        UUID player = UUID.randomUUID(); var file = directory.resolve(player + ".dat");
        assertThrows(java.io.IOException.class, () -> new OfflineInventory(directory, player));
        var old = original(); old.putInt("DataVersion", 0); NbtIo.writeCompressed(old, file);
        assertThrows(java.io.IOException.class, () -> new OfflineInventory(directory, player));
        java.nio.file.Files.writeString(file, "invalid");
        assertThrows(java.io.IOException.class, () -> new OfflineInventory(directory, player));
    }
}
