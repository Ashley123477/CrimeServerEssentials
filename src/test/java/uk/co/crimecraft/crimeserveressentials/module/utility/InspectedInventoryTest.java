package uk.co.crimecraft.crimeserveressentials.module.utility;

import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InspectedInventoryTest {
    private static RegistryAccess registries;
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY); }
    private CompoundTag item(int slot, boolean integer) {
        var tag = (CompoundTag)new ItemStack(Items.DIAMOND, 3).save(registries);
        if (integer) tag.putInt("Slot", slot); else tag.putByte("Slot", (byte)slot); return tag;
    }
    @Test void vanillaMappingsIncludeArmorOffhandAndPreserveUnknownSlots() {
        var data = new CompoundTag(); var inventory = new ListTag();
        inventory.add(item(100, false)); inventory.add(item(150, false)); var unknown = item(250, false); inventory.add(unknown); data.put("Inventory", inventory);
        var view = new InspectedInventory(InspectedInventory.offline(data, "inventory", registries), 0);
        assertEquals(3, view.getItem(36).getCount()); assertEquals(3, view.getItem(40).getCount());
        assertFalse(view.canPlaceItem(41, new ItemStack(Items.STONE)));
        view.getItem(40).shrink(1); view.saveMutatedStacks();
        assertTrue(data.getList("Inventory", Tag.TAG_COMPOUND).contains(unknown));
        var reopened = new InspectedInventory(InspectedInventory.offline(data, "inventory", registries), 0);
        assertEquals(2, reopened.getItem(40).getCount());
    }
    @Test void curiosFormatSupportsEquipmentCosmeticsAndKeepsModifiers() {
        // Curios NeoForge 9.5.1 format, verified against its serialized attachment implementation.
        var data = new CompoundTag(); var attachment = new CompoundTag(); var curios = new CompoundTag(); var list = new ListTag();
        var ring = new CompoundTag(); ring.putString("Identifier", "ring"); var handler = new CompoundTag(); handler.putString("Modifiers", "unchanged");
        for (String key : java.util.List.of("Stacks", "Cosmetics")) {
            var stacks = new CompoundTag(); stacks.putInt("Size", 2); var items = new ListTag(); items.add(item(1, true)); stacks.put("Items", items); handler.put(key, stacks);
        }
        ring.put("StacksHandler", handler); list.add(ring); curios.put("Curios", list); attachment.put("curios:inventory", curios); data.put("neoforge:attachments", attachment);
        var entries = InspectedInventory.offline(data, "curios", registries); assertEquals(4, entries.size());
        var view = new InspectedInventory(entries, 0); assertEquals(3, view.getItem(1).getCount()); assertEquals(3, view.getItem(3).getCount());
        view.setItem(3, new ItemStack(Items.EMERALD));
        assertEquals("unchanged", handler.getString("Modifiers"));
        var reopened = new InspectedInventory(InspectedInventory.offline(data, "curios", registries), 0);
        assertTrue(reopened.getItem(3).is(Items.EMERALD)); assertTrue(reopened.getItem(1).is(Items.DIAMOND));
    }
    @Test void enderChestHasTwentySevenSlotsAndDoesNotTouchMainInventory() {
        var data = new CompoundTag(); data.putString("Inventory", "untouched");
        var view = new InspectedInventory(InspectedInventory.offline(data, "enderchest", registries), 0);
        view.setItem(26, new ItemStack(Items.GOLD_INGOT)); view.setItem(27, new ItemStack(Items.DIAMOND));
        assertTrue(view.getItem(27).isEmpty()); assertEquals("untouched", data.getString("Inventory"));
        assertEquals(1, data.getList("EnderItems", Tag.TAG_COMPOUND).size());
    }
    @Test void changedEquipmentTopologyInvalidatesSlotsInsteadOfAccessingAnOrphanHandler() {
        var active = new java.util.concurrent.atomic.AtomicBoolean(true);
        var entry = new InspectedInventory.Entry("ring", () -> new ItemStack(Items.DIAMOND), stack -> fail("Invalid slot must not be edited"), stack -> true, active::get);
        var view = new InspectedInventory(java.util.List.of(entry), 0);
        assertTrue(view.valid()); assertTrue(view.getItem(0).is(Items.DIAMOND));
        active.set(false); assertFalse(view.valid()); assertTrue(view.getItem(0).isEmpty());
        assertFalse(view.canPlaceItem(0, new ItemStack(Items.EMERALD))); view.setItem(0, new ItemStack(Items.EMERALD));
    }
    @Test void missingModItemOpensReadOnlyAndPreservesOriginalNbt() {
        var data = new CompoundTag(); var inventory = new ListTag();
        var missing = new CompoundTag(); missing.putString("id", "moa_decor_bath:inodoro");
        missing.putInt("count", 2); missing.putByte("Slot", (byte) 0);
        var components = new CompoundTag(); components.putString("missing:custom", "keep exactly"); missing.put("components", components);
        inventory.add(missing); inventory.add(item(1, false)); data.put("Inventory", inventory);
        var original = data.copy();
        var view = new InspectedInventory(InspectedInventory.offline(data, "inventory", registries), 0);
        assertFalse(view.writable()); assertTrue(view.valid());
        assertTrue(view.getItem(0).is(Items.BARRIER)); assertEquals(3, view.getItem(1).getCount());
        var issue=InspectedInventory.offline(data,"inventory",registries).getFirst().issue();
        assertEquals("moa_decor_bath",issue.namespace());assertTrue(issue.reason().contains("not registered"));
        assertTrue(issue.slot().contains("Hotbar 1"));assertTrue(issue.components().contains("missing:custom"));
        assertTrue(view.getItem(0).get(net.minecraft.core.component.DataComponents.LORE).lines().stream().anyMatch(line->line.getString().contains("Hotbar 1")));
        assertFalse(view.canPlaceItem(0, new ItemStack(Items.STONE)));
        assertEquals(original, data, "Opening must not modify saved data");
        view.setItem(0, ItemStack.EMPTY); view.saveMutatedStacks();
        assertTrue(data.getList("Inventory", Tag.TAG_COMPOUND).contains(missing));
        assertFalse(data.getList("Inventory", Tag.TAG_COMPOUND).stream().anyMatch(tag -> ((CompoundTag) tag).getString("id").equals("minecraft:barrier")));
    }
    @Test void invalidComponentAlsoBlocksEditingAcrossPages() {
        var data = new CompoundTag(); var inventory = new ListTag(); var invalid = item(0, false);
        var components = new CompoundTag(); components.putString("minecraft:damage", "invalid integer"); invalid.put("components", components);
        inventory.add(invalid); data.put("EnderItems", inventory);
        var entries = InspectedInventory.offline(data, "enderchest", registries);
        assertTrue(entries.getFirst().issue().components().contains("minecraft:damage"));
        assertFalse(entries.getFirst().issue().reason().isBlank());
        assertFalse(new InspectedInventory(entries, 0).writable());
        assertFalse(new InspectedInventory(entries, 1).writable());
        assertTrue(new InspectedInventory(entries, 0).getItem(0).is(Items.BARRIER));
        assertEquals(invalid, data.getList("EnderItems", Tag.TAG_COMPOUND).getCompound(0));
    }

    @Test void duplicateSlotsPreserveEveryOriginalAndBlockEditing() {
        for (boolean invalidFirst : java.util.List.of(false, true)) {
            var data = new CompoundTag(); var saved = new ListTag();
            var first = item(0, false);
            if (invalidFirst) first.putString("id", "missing:original");
            var second = (CompoundTag) new ItemStack(Items.EMERALD, 2).save(registries);
            second.putByte("Slot", (byte) 0);
            saved.add(first); saved.add(second); saved.add(item(0, false)); data.put("Inventory", saved);
            var entries = InspectedInventory.offline(data, "inventory", registries);
            var view = new InspectedInventory(entries, 0);
            assertFalse(view.writable());
            assertTrue(entries.getFirst().issue().reason().contains("Conflicting"));
            view.setItem(1, new ItemStack(Items.STONE)); view.saveMutatedStacks();
            var duplicates = data.getList("Inventory", Tag.TAG_COMPOUND).stream()
                    .filter(tag -> ((CompoundTag) tag).getByte("Slot") == 0).toList();
            assertEquals(saved.stream().toList(), duplicates);
            assertFalse(duplicates.stream().anyMatch(tag -> ((CompoundTag) tag).getString("id").equals("minecraft:barrier")));
        }
    }
}
