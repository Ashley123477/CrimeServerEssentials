package uk.co.crimecraft.crimeserveressentials.module.snapshot;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import uk.co.crimecraft.crimeserveressentials.module.utility.InspectedInventory;

/** Stable named slots, including empty slots, preserve the complete layout and item components. */
public final class SnapshotInventory {
    private SnapshotInventory() {}
    public static List<InspectedInventory.Entry> entries(ServerPlayer player) throws ReflectiveOperationException {
        var result = new ArrayList<>(InspectedInventory.online(player, "inventory"));
        result.addAll(InspectedInventory.online(player, "curios"));
        return List.copyOf(result);
    }
    public static CompoundTag capture(ServerPlayer player) throws ReflectiveOperationException { return capture(player, entries(player)); }
    public static CompoundTag capture(ServerPlayer player, List<InspectedInventory.Entry> entries) {
        var result = new CompoundTag(); result.putInt("version", 1);
        var slots = new ListTag();
        for (var entry : entries) {
            if (!entry.active().getAsBoolean()) throw new IllegalStateException("Inventory layout changed");
            var slot = new CompoundTag(); slot.putString("slot", entry.label());
            var stack = entry.get().get(); slot.put("item", stack.isEmpty() ? new CompoundTag() : stack.copy().save(player.registryAccess())); slots.add(slot);
        }
        result.put("slots", slots); return result;
    }
    public record Contents(List<String> labels, List<ItemStack> items) {}
    public static Contents decode(CompoundTag data, net.minecraft.core.HolderLookup.Provider registries) {
        if (data.getInt("version") != 1 || !data.contains("slots", Tag.TAG_LIST)) throw new IllegalArgumentException("Unsupported snapshot format");
        var slots = data.getList("slots", Tag.TAG_COMPOUND);
        if (slots.size() < 41 || slots.size() > 4137) throw new IllegalArgumentException("Invalid snapshot slot count");
        var labels = new ArrayList<String>(); var items = new ArrayList<ItemStack>(); var seen = new HashSet<String>();
        for (var raw : slots) {
            var slot = (CompoundTag) raw; String label = slot.getString("slot");
            if (label.isEmpty() || !seen.add(label) || !slot.contains("item", Tag.TAG_COMPOUND)) throw new IllegalArgumentException("Invalid snapshot slot");
            var item = slot.getCompound("item");
            var decoded = item.isEmpty() ? ItemStack.EMPTY : ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), item).result()
                    .orElseThrow(() -> new IllegalArgumentException("Unreadable item in " + label + "; restore the missing mod/components first"));
            labels.add(label); items.add(decoded);
        }
        return new Contents(List.copyOf(labels), List.copyOf(items));
    }
    public static void validate(List<InspectedInventory.Entry> target, Contents contents) {
        if (target.size() != contents.items().size()) throw new IllegalArgumentException("Recipient's Curios layout differs from the snapshot");
        for (int i = 0; i < target.size(); i++) {
            var slot = target.get(i); var item = contents.items().get(i);
            if (!slot.label().equals(contents.labels().get(i)) || !slot.active().getAsBoolean() || !slot.writable()
                    || !item.isEmpty() && !slot.valid().test(item)) throw new IllegalArgumentException("Recipient cannot accept snapshot slot " + contents.labels().get(i));
        }
    }
    public static int differences(CompoundTag before, CompoundTag after) {
        var a = before.getList("slots", Tag.TAG_COMPOUND); var b = after.getList("slots", Tag.TAG_COMPOUND);
        int changed = Math.abs(a.size() - b.size());
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) if (!a.get(i).equals(b.get(i))) changed++;
        return changed;
    }
}
