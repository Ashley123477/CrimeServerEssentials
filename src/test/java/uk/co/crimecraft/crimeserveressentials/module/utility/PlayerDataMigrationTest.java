package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.storage.LevelResource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlayerDataMigrationTest {
    @TempDir Path root;
    @BeforeAll static void bootstrap(){SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();}
    private CompoundTag legacy(){
        var tag=new CompoundTag();tag.putInt("DataVersion",2975);tag.putString("Dimension","minecraft:overworld");
        var pos=new ListTag();for(double n:new double[]{15.5,65,12.5})pos.add(DoubleTag.valueOf(n));tag.put("Pos",pos);
        var inventory=new ListTag();var item=new CompoundTag();item.putByte("Slot",(byte)0);item.putString("id","minecraft:stone");item.putByte("Count",(byte)3);inventory.add(item);tag.put("Inventory",inventory);
        var mod=new CompoundTag();mod.putLong("balance",123456);tag.put("sample:payload",mod.copy());tag.put("ForgeCaps",mod.copy());
        var bukkit=new CompoundTag();bukkit.putString("lastKnownName","LegacyResident");tag.put("bukkit",bukkit);return tag;
    }
    @Test void actualVanillaFixerUpgradesInventoryWithoutLosingCustomDataAndRetainsExactOriginal()throws Exception{
        var directory=Files.createDirectories(root.resolve("playerdata"));var backups=root.resolve("backups");var id=UUID.randomUUID();var file=directory.resolve(id+".dat");var original=legacy();NbtIo.writeCompressed(original,file);byte[] bytes=Files.readAllBytes(file);
        var result=PlayerDataMigration.migrate(directory,backups,DataFixers.getDataFixer());assertEquals(new PlayerDataMigration.Result(1,0,0),result);
        var saved=new OfflineInventory(directory,id).data();assertEquals(SharedConstants.getCurrentVersion().getDataVersion().getVersion(),saved.getInt("DataVersion"));
        assertEquals(original.get("sample:payload"),saved.get("sample:payload"));assertEquals(original.get("ForgeCaps"),saved.get("ForgeCaps"));assertEquals(original.get("Pos"),saved.get("Pos"));assertEquals(original.get("bukkit"),saved.get("bukkit"));
        var item=saved.getList("Inventory",Tag.TAG_COMPOUND).getCompound(0);assertEquals("minecraft:stone",item.getString("id"));assertEquals(3,item.getInt("count"));
        try(var files=Files.list(backups)){var copies=files.toList();assertEquals(1,copies.size());assertArrayEquals(bytes,Files.readAllBytes(copies.getFirst()));}
        byte[] converted=Files.readAllBytes(file);assertEquals(new PlayerDataMigration.Result(0,1,0),PlayerDataMigration.migrate(directory,backups,DataFixers.getDataFixer()));assertArrayEquals(converted,Files.readAllBytes(file));
    }
    @Test void corruptAndFutureSavesAreLeftByteForByteUntouched()throws Exception{
        var directory=Files.createDirectories(root.resolve("playerdata"));var bad=directory.resolve(UUID.randomUUID()+".dat");Files.writeString(bad,"broken");var future=directory.resolve(UUID.randomUUID()+".dat");var tag=legacy();tag.putInt("DataVersion",Integer.MAX_VALUE);NbtIo.writeCompressed(tag,future);byte[] before=Files.readAllBytes(future);
        assertEquals(new PlayerDataMigration.Result(0,0,2),PlayerDataMigration.migrate(directory,root.resolve("backups"),DataFixers.getDataFixer()));assertArrayEquals(before,Files.readAllBytes(future));assertEquals("broken",Files.readString(bad));assertFalse(Files.exists(root.resolve("backups")));
    }
    @Test void namesFromOldMetadataResolveBeforeLoginAndAmbiguousNamesAreRejected()throws Exception{
        var directory=Files.createDirectories(root.resolve("playerdata"));var id=UUID.randomUUID();NbtIo.writeCompressed(legacy(),directory.resolve(id+".dat"));var server=mock(MinecraftServer.class);when(server.getServerDirectory()).thenReturn(root);when(server.getWorldPath(LevelResource.ROOT)).thenReturn(root);when(server.getWorldPath(LevelResource.PLAYER_DATA_DIR)).thenReturn(directory);
        try{SavedPlayerIndex.load(server);assertEquals(id,SavedPlayerIndex.find(server,"legacyresident").orElseThrow().getId());NbtIo.writeCompressed(legacy(),directory.resolve(UUID.randomUUID()+".dat"));SavedPlayerIndex.load(server);assertTrue(SavedPlayerIndex.find(server,"LegacyResident").isEmpty());assertTrue(SavedPlayerIndex.ambiguous(server,"LegacyResident"));}finally{SavedPlayerIndex.clear();}
    }
    @Test void neoforgeUsernameCacheCanIdentifyUuidOnlySavesWithoutInventingPlayers()throws Exception{
        var directory=Files.createDirectories(root.resolve("playerdata"));var id=UUID.randomUUID();var tag=legacy();tag.remove("bukkit");NbtIo.writeCompressed(tag,directory.resolve(id+".dat"));
        Files.writeString(root.resolve("usernamecache.json"),"{\""+id+"\":\"CachedResident\",\""+UUID.randomUUID()+"\":\"NoSavedPlayer\"}");
        var server=mock(MinecraftServer.class);when(server.getServerDirectory()).thenReturn(root);when(server.getWorldPath(LevelResource.ROOT)).thenReturn(root);when(server.getWorldPath(LevelResource.PLAYER_DATA_DIR)).thenReturn(directory);
        try{SavedPlayerIndex.load(server);assertEquals(id,SavedPlayerIndex.find(server,"CachedResident").orElseThrow().getId());assertTrue(SavedPlayerIndex.find(server,"NoSavedPlayer").isEmpty());}finally{SavedPlayerIndex.clear();}
    }
}
