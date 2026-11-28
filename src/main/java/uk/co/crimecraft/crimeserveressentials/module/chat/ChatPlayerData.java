package uk.co.crimecraft.crimeserveressentials.module.chat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** UUID-based world data survives logout, death, dimensions and server restarts. */
public final class ChatPlayerData extends SavedData {
    private static final Factory<ChatPlayerData> FACTORY = new Factory<>(ChatPlayerData::new, ChatPlayerData::load);
    private final Map<UUID, String> nicknames = new HashMap<>();
    private final Map<UUID, String> tags = new HashMap<>();

    public static ChatPlayerData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "crimeserveressentials_chat");
    }

    public String nickname(UUID player) { return nicknames.getOrDefault(player, ""); }
    public String tag(UUID player) { return tags.getOrDefault(player, ""); }
    public void nickname(UUID player, String value) { update(nicknames, player, value); }
    public void tag(UUID player, String value) { update(tags, player, value); }

    private void update(Map<UUID, String> values, UUID player, String value) {
        String previous = values.getOrDefault(player, "");
        if (previous.equals(value)) return;
        if (value.isEmpty()) values.remove(player);
        else values.put(player, value);
        setDirty();
    }

    public static ChatPlayerData load(CompoundTag nbt, HolderLookup.Provider registries) {
        var data = new ChatPlayerData();
        read(nbt.getCompound("nicknames"), data.nicknames);
        read(nbt.getCompound("tags"), data.tags);
        return data;
    }

    private static void read(CompoundTag nbt, Map<UUID, String> values) {
        for (String key : nbt.getAllKeys()) {
            try {
                String value = nbt.getString(key);
                if (!value.isEmpty() && value.length() <= 128) values.put(UUID.fromString(key), value);
            } catch (IllegalArgumentException invalidUuid) { /* Ignore malformed entries only. */ }
        }
    }

    @Override public CompoundTag save(CompoundTag nbt, HolderLookup.Provider registries) {
        var nicknameNbt = new CompoundTag();
        var tagsNbt = new CompoundTag();
        nicknames.forEach((player, nickname) -> nicknameNbt.putString(player.toString(), nickname));
        tags.forEach((player, tag) -> tagsNbt.putString(player.toString(), tag));
        nbt.put("nicknames", nicknameNbt);
        nbt.put("tags", tagsNbt);
        return nbt;
    }
}
