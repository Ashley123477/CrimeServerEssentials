package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

/** Pages contain live online slots or detached offline slots; padding can never store an item. */
public final class InspectedInventory extends SimpleContainer {
    public record Entry(String label, Supplier<ItemStack> get, Consumer<ItemStack> set, java.util.function.Predicate<ItemStack> valid, java.util.function.BooleanSupplier active, boolean writable, SavedItemDiagnostics.Issue issue) {
        public Entry(String label, Supplier<ItemStack> get, Consumer<ItemStack> set, java.util.function.Predicate<ItemStack> valid, java.util.function.BooleanSupplier active, boolean writable) { this(label, get, set, valid, active, writable, null); }
        public Entry(String label, Supplier<ItemStack> get, Consumer<ItemStack> set, java.util.function.Predicate<ItemStack> valid, java.util.function.BooleanSupplier active) { this(label, get, set, valid, active, true); }
        public Entry(String label, Supplier<ItemStack> get, Consumer<ItemStack> set, java.util.function.Predicate<ItemStack> valid) { this(label, get, set, valid, () -> true); }
    }
    private final List<Entry> entries;
    private final int offset;
    public InspectedInventory(List<Entry> entries, int page) { super(54); this.entries = entries; offset = page * 54; }
    public boolean present(int slot) { return slot >= 0 && slot < 54 && offset + slot < entries.size() && entries.get(offset + slot).active.getAsBoolean(); }
    public boolean valid() { return entries.stream().allMatch(entry -> entry.active.getAsBoolean()); }
    public boolean writable() { return entries.stream().allMatch(Entry::writable); }
    @Override public ItemStack getItem(int slot) { return present(slot) ? entries.get(offset + slot).get.get() : ItemStack.EMPTY; }
    @Override public void setItem(int slot, ItemStack stack) { if (present(slot)) entries.get(offset + slot).set.accept(stack); }
    @Override public ItemStack removeItem(int slot, int amount) { var stack = getItem(slot); var removed = stack.split(amount); setChanged(); return removed; }
    @Override public ItemStack removeItemNoUpdate(int slot) { var stack = getItem(slot); setItem(slot, ItemStack.EMPTY); return stack; }
    @Override public boolean isEmpty() { for (int i = 0; i < 54; i++) if (!getItem(i).isEmpty()) return false; return true; }
    @Override public void setChanged() { }
    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return present(slot) && entries.get(offset + slot).valid.test(stack); }
    @Override public void clearContent() { for (int i = 0; i < 54; i++) setItem(i, ItemStack.EMPTY); }
    public static List<Entry> online(ServerPlayer player, String section) throws ReflectiveOperationException {
        var result = new ArrayList<Entry>();
        if (section.equals("curios")) {
            try {
                var api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
                var inventory = (Optional<?>) api.getMethod("getCuriosInventory", net.minecraft.world.entity.LivingEntity.class).invoke(null, player);
                if (inventory.isEmpty()) return result;
                var type = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
                var stacksType = Class.forName("top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler");
                var map = (java.util.Map<?, ?>) type.getMethod("getCurios").invoke(inventory.get());
                for (var key : map.keySet().stream().map(Object::toString).sorted().toList()) {
                    for (String kind : List.of("getStacks", "getCosmeticStacks")) {
                        var handler = (IItemHandlerModifiable) stacksType.getMethod(kind).invoke(map.get(key));
                        var group = map.get(key);
                        int originalSize = handler.getSlots();
                        if (handler.getSlots() + result.size() > 4096) throw new IllegalArgumentException("Too many Curios slots");
                        for (int i = 0; i < handler.getSlots(); i++) {
                            int index = i;
                            result.add(new Entry(key + (kind.equals("getStacks") ? "" : " cosmetic") + " " + (i + 1),
                                    () -> handler.getStackInSlot(index), stack -> handler.setStackInSlot(index, stack), stack -> handler.isItemValid(index, stack), () -> {
                                        try {
                                            var current = (java.util.Map<?, ?>) type.getMethod("getCurios").invoke(inventory.get());
                                            return handler.getSlots() == originalSize && current.get(key) == group && stacksType.getMethod(kind).invoke(group) == handler;
                                        } catch (ReflectiveOperationException failure) { return false; }
                                    }));
                        }
                    }
                }
            } catch (ClassNotFoundException absent) { return result; }
        } else {
            var container = section.equals("enderchest") ? player.getEnderChestInventory() : player.getInventory();
            for (int i = 0; i < container.getContainerSize(); i++) {
                int index = i;
                result.add(new Entry(label(section, i), () -> container.getItem(index), stack -> { container.setItem(index, stack); container.setChanged(); }, stack -> true));
            }
        }
        return result;
    }
    public static List<Entry> offline(CompoundTag data, String section, HolderLookup.Provider registries) {
        var result = new ArrayList<Entry>();
        if (section.equals("curios")) {
            var curios = data.getCompound("neoforge:attachments").getCompound("curios:inventory").getList("Curios", Tag.TAG_COMPOUND);
            for (int i = 0; i < curios.size() && result.size() < 4096; i++) {
                var type = curios.getCompound(i);
                var stacks = type.getCompound("StacksHandler");
                for (String kind : List.of("Stacks", "Cosmetics")) {
                    if (!stacks.contains(kind, Tag.TAG_COMPOUND)) continue;
                    var handler = stacks.getCompound(kind);
                    int size = handler.getInt("Size");
                    if (size < 0 || size + result.size() > 4096) throw new IllegalArgumentException("Unsupported Curios slot count");
                    addSaved(result, handler, "Items", size,
                            index -> index, true, type.getString("Identifier") + " " + kind, registries);
                }
            }
        } else {
            boolean ender = section.equals("enderchest");
            addSaved(result, data, ender ? "EnderItems" : "Inventory", ender ? 27 : 41,
                    index -> index < 36 || ender ? index : index < 40 ? 100 + index - 36 : 150, false, section, registries);
        }
        return result;
    }
    private static void addSaved(List<Entry> entries, CompoundTag parent, String key, int size, java.util.function.IntUnaryOperator slotId,
                                 boolean integerSlots, String label, HolderLookup.Provider registries) {
        var saved = parent.getList(key, Tag.TAG_COMPOUND);
        var items = new ItemStack[size];
        var originals = new CompoundTag[size];
        var blocked = new boolean[size];
        var issues = new SavedItemDiagnostics.Issue[size];
        var extra = new ListTag();
        java.util.Arrays.fill(items, ItemStack.EMPTY);
        for (int n = 0; n < saved.size(); n++) {
            var item = saved.getCompound(n);
            int slot = integerSlots ? item.getInt("Slot") : item.getByte("Slot") & 255;
            boolean recognized = false;
            for (int i = 0; i < size; i++) if (slotId.applyAsInt(i) == slot) {
                // Reject partial codec results: they can silently discard invalid components.
                var result = ItemStack.CODEC.parse(registries.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), item);
                var decoded = result.result();
                boolean duplicate = originals[i] != null;
                if (decoded.isPresent() && !blocked[i] && !duplicate) items[i] = decoded.get();
                else {
                    if (duplicate && !blocked[i]) extra.add(originals[i].copy());
                    blocked[i] = true;
                    extra.add(item.copy());
                    String slotLabel = label.equals("inventory") || label.equals("enderchest") ? label(label, i) : label + " " + (i + 1);
                    issues[i] = SavedItemDiagnostics.diagnose(slotLabel + " (saved slot " + slot + ")", item,
                            duplicate ? "Conflicting saved entries for this slot." : result.error().map(error -> error.message()).orElse("Invalid saved item."));
                    items[i] = issues[i].marker();
                }
                if (!duplicate) originals[i] = item.copy();
                recognized = true;
            }
            if (!recognized) extra.add(item.copy());
        }
        Runnable save = () -> {
            var list = new ListTag();
            for (var tag : extra) list.add(tag.copy());
            for (int i = 0; i < size; i++) if (!blocked[i] && !items[i].isEmpty()) {
                var tag = (CompoundTag) items[i].save(registries);
                if (integerSlots) tag.putInt("Slot", slotId.applyAsInt(i)); else tag.putByte("Slot", (byte) slotId.applyAsInt(i));
                list.add(tag);
            }
            parent.put(key, list);
        };
        for (int i = 0; i < size; i++) {
            int index = i;
            String slotLabel = label.equals("inventory") || label.equals("enderchest") ? label(label, i) : label + " " + (i + 1);
            entries.add(new Entry(slotLabel + (blocked[i] ? " | unreadable saved item" : ""), () -> items[index],
                    stack -> { if (!blocked[index]) { items[index] = stack; save.run(); } }, stack -> !blocked[index], () -> true, !blocked[i], issues[i]));
        }
    }
    public void saveMutatedStacks() { for (int i = 0; i < 54; i++) if (present(i)) setItem(i, getItem(i)); }
    private static String label(String section, int index) {
        if (!section.equals("inventory")) return "Ender chest " + (index + 1);
        if (index < 9) return "Hotbar " + (index + 1);
        if (index < 36) return "Inventory " + (index - 8);
        return switch (index) { case 36 -> "Boots"; case 37 -> "Leggings"; case 38 -> "Chestplate"; case 39 -> "Helmet"; default -> "Offhand"; };
    }
}
