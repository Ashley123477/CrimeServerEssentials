package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** UUID keyed persistent administrative and communication settings. */
public final class AdminData extends SavedData {
    private static final Factory<AdminData> FACTORY = new Factory<>(AdminData::new, AdminData::load);
    private CompoundTag root = new CompoundTag();
    public static AdminData get(MinecraftServer server) { return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "crimeserveressentials_admin"); }
    public CompoundTag player(UUID id) {
        String key = id.toString();
        if (!root.contains(key)) { root.put(key, new CompoundTag()); setDirty(); }
        return root.getCompound(key);
    }
    public CompoundTag spawn() { return root.getCompound("spawn"); }
    public void spawn(CompoundTag value) { root.put("spawn", value); setDirty(); }
    public boolean flag(UUID id, String key) { return player(id).getBoolean(key); }
    public void flag(UUID id, String key, boolean value) { player(id).putBoolean(key, value); setDirty(); }
    public java.util.List<UUID> ipSubjects(String address) {
        String key = com.google.common.hash.Hashing.sha256().hashString(address, java.nio.charset.StandardCharsets.UTF_8).toString();
        var stored = root.getCompound("moderationIpSubjects").getList(key, net.minecraft.nbt.Tag.TAG_STRING);
        var result = new java.util.ArrayList<UUID>();
        for (int i = 0; i < stored.size(); i++) try { result.add(UUID.fromString(stored.getString(i))); } catch (IllegalArgumentException ignored) {}
        return result;
    }
    public void ipSubjects(String address, java.util.List<UUID> subjects) {
        String key = com.google.common.hash.Hashing.sha256().hashString(address, java.nio.charset.StandardCharsets.UTF_8).toString();
        var index = root.getCompound("moderationIpSubjects");
        if (subjects.isEmpty()) index.remove(key);
        else {
            var stored = new net.minecraft.nbt.ListTag();
            subjects.stream().distinct().forEach(id -> stored.add(net.minecraft.nbt.StringTag.valueOf(id.toString())));
            index.put(key, stored);
        }
        root.put("moderationIpSubjects", index); setDirty();
    }
    public static AdminData load(CompoundTag tag, HolderLookup.Provider provider) { var data = new AdminData(); data.root = tag.copy(); return data; }
    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) { return root.copy(); }
}
