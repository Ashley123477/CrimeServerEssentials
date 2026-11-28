package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import com.mojang.datafixers.DataFixer;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.*;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;

/** Startup-only vanilla schema upgrades; no fake login, capability initialization or name guessing. */
public final class PlayerDataMigration {
    public record Result(int upgraded,int current,int skipped) {}
    private PlayerDataMigration() {}
    public static void register(IEventBus bus){
        bus.addListener((ServerAboutToStartEvent event)->{
            var server=event.getServer();var directory=server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
            if(EssentialsConfig.MIGRATE_PLAYER_DATA.get()){
                var result=migrate(directory,server.getWorldPath(LevelResource.ROOT).resolve("crimeserveressentials/playerdata-backups"),server.getFixerUpper());
                com.mojang.logging.LogUtils.getLogger().info("Player data startup migration: {} upgraded, {} current, {} skipped. Original files are retained in crimeserveressentials/playerdata-backups.",result.upgraded(),result.current(),result.skipped());
            }
            SavedPlayerIndex.load(server);
        });
        bus.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event)->{if(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)SavedPlayerIndex.remember(player);});
        bus.addListener((ServerStoppedEvent event)->SavedPlayerIndex.clear());
    }
    public static Result migrate(Path directory,Path backups,DataFixer fixer){
        int upgraded=0,current=0,skipped=0;
        if(!Files.isDirectory(directory))return new Result(0,0,0);
        try(var files=Files.newDirectoryStream(directory,"*.dat")){
            for(Path file:files){
                if(!file.getFileName().toString().matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.dat"))continue;
                try{if(upgrade(file,backups,fixer))upgraded++;else current++;}
                catch(Exception failure){skipped++;com.mojang.logging.LogUtils.getLogger().warn("Player data migration left {} unchanged: {}",file.getFileName(),failure.getMessage());}
            }
        }catch(IOException failure){com.mojang.logging.LogUtils.getLogger().error("Cannot scan saved player data for startup migration",failure);skipped++;}
        return new Result(upgraded,current,skipped);
    }
    static boolean upgrade(Path file,Path backups,DataFixer fixer)throws IOException {
        byte[] original=bytes(file);var source=NbtIo.readCompressed(file,NbtAccounter.create(OfflineInventory.MAX_BYTES));
        int old=NbtUtils.getDataVersion(source,-1),current=SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        if(old>current)throw new IOException("Saved by a newer Minecraft version; downgrade refused");
        if(old==current)return false;
        CompoundTag converted;
        try{converted=DataFixTypes.PLAYER.updateToCurrentVersion(fixer,source.copy(),old);}
        catch(RuntimeException failure){throw new IOException("Minecraft data fixer could not convert this player",failure);}
        converted.putInt("DataVersion",current);
        // Unknown mod root fields must survive conversion intact. Minecraft owns the vanilla fields.
        for(String key:source.getAllKeys())if((key.contains(":")||Set.of("ForgeCaps","ForgeData","PersistentData","bukkit").contains(key))&&!Objects.equals(source.get(key),converted.get(key)))
            throw new IOException("Conversion changed mod field "+key+"; manual review required");
        Path temporary=Files.createTempFile(file.getParent(),"cse-player-upgrade-",".tmp");
        try {
            NbtIo.writeCompressed(converted,temporary);bytes(temporary);
            if(!converted.equals(NbtIo.readCompressed(temporary,NbtAccounter.create(OfflineInventory.MAX_BYTES))))throw new IOException("Converted data verification failed");
            if(!Arrays.equals(original,bytes(file)))throw new IOException("Player data changed during conversion");
            Files.createDirectories(backups);
            Path backup=backups.resolve(file.getFileName()+".v"+old+"."+hash(original)+".backup");
            if(!Files.exists(backup))Files.write(backup,original,StandardOpenOption.CREATE_NEW);
            if(!Arrays.equals(original,bytes(backup)))throw new IOException("Original backup verification failed");
            if(!Arrays.equals(original,bytes(file)))throw new IOException("Player data changed before replacement");
            Files.move(temporary,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            return true;
        }finally{try{Files.deleteIfExists(temporary);}catch(IOException failure){com.mojang.logging.LogUtils.getLogger().warn("Could not remove migration temporary file {}",temporary);}}
    }
    private static byte[] bytes(Path file)throws IOException {
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>OfflineInventory.MAX_BYTES)throw new IOException("Unsupported or oversized player file");
        try(var input=Files.newInputStream(file)){var bytes=input.readNBytes((int)OfflineInventory.MAX_BYTES+1);if(bytes.length>OfflineInventory.MAX_BYTES)throw new IOException("Player file exceeds size bound");return bytes;}
    }
    private static String hash(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}}
}
