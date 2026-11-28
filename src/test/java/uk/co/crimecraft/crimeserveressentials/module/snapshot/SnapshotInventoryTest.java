package uk.co.crimecraft.crimeserveressentials.module.snapshot;

import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import org.junit.jupiter.api.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.InspectedInventory;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SnapshotInventoryTest {
    private static RegistryAccess registries;
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY); }
    private ServerPlayer player() {
        var player = mock(ServerPlayer.class); when(player.registryAccess()).thenReturn(registries);
        when(player.getInventory()).thenReturn(new Inventory(player)); return player;
    }
    @Test void completeCaptureIncludesEmptySlotsArmourOffhandEquipmentCosmeticsAndComponents() throws Exception {
        var player = player(); player.getInventory().setItem(36, new ItemStack(Items.DIAMOND_BOOTS)); player.getInventory().setItem(40, new ItemStack(Items.SHIELD));
        var diamond = new ItemStack(Items.DIAMOND, 3); diamond.set(DataComponents.CUSTOM_NAME, Component.literal("Calemi's ring"));
        var entries = new ArrayList<>(InspectedInventory.online(player, "inventory"));
        entries.add(new InspectedInventory.Entry("ring 1", () -> diamond, stack -> {}, stack -> true));
        entries.add(new InspectedInventory.Entry("ring cosmetic 1", () -> ItemStack.EMPTY, stack -> {}, stack -> true));
        var original = SnapshotInventory.capture(player, entries);
        var contents = SnapshotInventory.decode(SnapshotStore.decode(SnapshotStore.encode(original)), registries);
        assertEquals(43, contents.items().size()); assertTrue(contents.items().get(0).isEmpty());
        assertEquals("Boots", contents.labels().get(36)); assertTrue(contents.items().get(36).is(Items.DIAMOND_BOOTS));
        assertEquals("Offhand", contents.labels().get(40)); assertTrue(contents.items().get(40).is(Items.SHIELD));
        assertEquals("ring cosmetic 1", contents.labels().get(42)); assertTrue(ItemStack.matches(diamond, contents.items().get(41)));
        SnapshotInventory.validate(entries, contents);
        diamond.setCount(1); assertEquals(3, contents.items().get(41).getCount(), "Capture must be detached from live stacks");
    }
    @Test void layoutChangesAndRejectedCuriosItemsBlockAllRestorationBeforeWrites() throws Exception {
        var player = player(); var entries = new ArrayList<>(InspectedInventory.online(player, "inventory"));
        entries.add(new InspectedInventory.Entry("ring 1", () -> new ItemStack(Items.DIAMOND), stack -> fail("Validation must never write"), stack -> false));
        var contents = SnapshotInventory.decode(SnapshotInventory.capture(player, entries), registries);
        assertThrows(IllegalArgumentException.class, () -> SnapshotInventory.validate(entries, contents));
        assertThrows(IllegalArgumentException.class, () -> SnapshotInventory.validate(entries.subList(0, 41), contents));
        entries.set(41, new InspectedInventory.Entry("necklace 1", () -> ItemStack.EMPTY, stack -> fail(), stack -> true));
        assertThrows(IllegalArgumentException.class, () -> SnapshotInventory.validate(entries, contents));
    }
    @Test void missingModItemsInvalidComponentsDuplicateSlotsAndVersionsAreRejected() throws Exception {
        var player = player(); var data = SnapshotInventory.capture(player, InspectedInventory.online(player, "inventory"));
        var slot = data.getList("slots", Tag.TAG_COMPOUND).getCompound(0); var item = new CompoundTag(); item.putString("id", "missing:item"); item.putInt("count", 1); slot.put("item", item);
        assertThrows(IllegalArgumentException.class, () -> SnapshotInventory.decode(data, registries));
        slot.put("item", new ItemStack(Items.DIAMOND).save(registries));
        var components = new CompoundTag(); components.putString("minecraft:damage", "broken"); slot.getCompound("item").put("components", components);
        assertThrows(IllegalArgumentException.class, () -> SnapshotInventory.decode(data, registries));
        slot.put("item", new CompoundTag()); data.getList("slots", Tag.TAG_COMPOUND).getCompound(1).putString("slot", slot.getString("slot"));
        assertThrows(IllegalArgumentException.class, () -> SnapshotInventory.decode(data, registries));
        data.putInt("version", 999); assertThrows(IllegalArgumentException.class, () -> SnapshotInventory.decode(data, registries));
    }
}
