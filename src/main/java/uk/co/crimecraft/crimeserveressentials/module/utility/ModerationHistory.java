package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Append-only, UUID-keyed history; never stores connection addresses in player records. */
public final class ModerationHistory {
    public static final int RETAINED_ENTRIES = 1000;
    private ModerationHistory() {}

    public static void record(CommandSourceStack source, UUID target, String action, String reason, long expires) {
        append(AdminData.get(source.getServer()), target, action, reason, source.getTextName(),
                source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player ? player.getUUID().toString() : "",
                System.currentTimeMillis(), expires);
    }

    static void append(AdminData data, UUID target, String action, String reason, String staff, String staffId, long time, long expires) {
        var owner = data.player(target);
        ListTag history = owner.getList("moderationHistory", Tag.TAG_COMPOUND);
        var entry = new CompoundTag();
        entry.putString("action", action); entry.putString("reason", reason);
        entry.putString("staff", staff); entry.putString("staffId", staffId);
        entry.putLong("time", time); entry.putLong("expires", expires);
        history.add(entry);
        while (history.size() > RETAINED_ENTRIES) history.remove(0);
        owner.put("moderationHistory", history); data.setDirty();
    }

    public static ListTag entries(AdminData data, UUID target) {
        return data.player(target).getList("moderationHistory", Tag.TAG_COMPOUND).copy();
    }
    public static void system(net.minecraft.server.MinecraftServer server,UUID target,String action,String reason){
        append(AdminData.get(server),target,action,reason,"Server","",System.currentTimeMillis(),0);
    }
}
