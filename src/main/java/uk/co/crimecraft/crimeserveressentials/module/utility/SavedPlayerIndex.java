package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.nio.file.*;
import java.util.*;
import com.mojang.authlib.GameProfile;
import com.google.gson.*;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/** Existing local evidence only. UUID-only saves remain accessible without a cached name. */
public final class SavedPlayerIndex {
    private static final Map<String,Map<UUID,GameProfile>> NAMES=new HashMap<>();
    private static MinecraftServer owner;
    private SavedPlayerIndex() {}
    static void load(MinecraftServer server){
        clear();owner=server;
        var directory=server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
        for(Path cache:List.of(server.getServerDirectory().resolve("usercache.json"),server.getWorldPath(LevelResource.ROOT).resolve("usercache.json"))) {
            if(!Files.isRegularFile(cache))continue;
            try{
                if(Files.size(cache)>4*1024*1024)continue;
                try(var reader=Files.newBufferedReader(cache)){
                    for(var item:JsonParser.parseReader(reader).getAsJsonArray())try{
                        var entry=item.getAsJsonObject();UUID id=UUID.fromString(entry.get("uuid").getAsString());
                        if(Files.isRegularFile(directory.resolve(id+".dat")))add(id,entry.get("name").getAsString());
                    }catch(RuntimeException malformed){/* One invalid cache entry does not hide valid saves. */}
                }
            }catch(Exception invalid){com.mojang.logging.LogUtils.getLogger().warn("Cannot index local profile cache {}: {}",cache,invalid.getMessage());}
        }
        for(Path cache:List.of(server.getServerDirectory().resolve("usernamecache.json"),server.getWorldPath(LevelResource.ROOT).resolve("usernamecache.json"))) {
            if(!Files.isRegularFile(cache))continue;
            try{if(Files.size(cache)>4*1024*1024)continue;try(var reader=Files.newBufferedReader(cache)){
                for(var entry:JsonParser.parseReader(reader).getAsJsonObject().entrySet())try{
                    UUID id=UUID.fromString(entry.getKey());if(Files.isRegularFile(directory.resolve(id+".dat")))add(id,entry.getValue().getAsString());
                }catch(RuntimeException malformed){/* Ignore invalid entries individually. */}
            }}catch(Exception invalid){com.mojang.logging.LogUtils.getLogger().warn("Cannot index local username cache {}: {}",cache,invalid.getMessage());}
        }
        if(!Files.isDirectory(directory))return;
        try(var files=Files.newDirectoryStream(directory,"*.dat")){
            for(var file:files)try {
                String filename=file.getFileName().toString();UUID id=UUID.fromString(filename.substring(0,filename.length()-4));
                if(Files.size(file)>OfflineInventory.MAX_BYTES)continue;
                var tag=NbtIo.readCompressed(file,NbtAccounter.create(OfflineInventory.MAX_BYTES));
                add(id,tag.getCompound("bukkit").getString("lastKnownName"));
                add(id,tag.getString("LastKnownName"));
            }catch(Exception invalid){/* Unsupported saves cannot contribute guessed identities. */}
        }catch(java.io.IOException failure){com.mojang.logging.LogUtils.getLogger().warn("Cannot index player names: {}",failure.getMessage());}
    }
    private static void add(UUID id,String name){if(name.matches("[A-Za-z0-9_]{1,16}"))NAMES.computeIfAbsent(name.toLowerCase(Locale.ROOT),key->new HashMap<>()).put(id,new GameProfile(id,name));}
    static void remember(ServerPlayer player){if(owner==player.getServer())add(player.getUUID(),player.getGameProfile().getName());}
    public static Optional<GameProfile> find(MinecraftServer server,String name){
        if(owner!=server)return Optional.empty();var matches=NAMES.get(name.toLowerCase(Locale.ROOT));
        return matches!=null&&matches.size()==1?Optional.of(matches.values().iterator().next()):Optional.empty();
    }
    public static List<String> names(MinecraftServer server){return owner==server?NAMES.values().stream().filter(m->m.size()==1).map(m->m.values().iterator().next().getName()).sorted().toList():List.of();}
    public static boolean ambiguous(MinecraftServer server,String name){var matches=owner==server?NAMES.get(name.toLowerCase(Locale.ROOT)):null;return matches!=null&&matches.size()>1;}
    static void clear(){NAMES.clear();owner=null;}
}
