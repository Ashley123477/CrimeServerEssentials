package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VirtualFurnaceTest {
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @Test void consumesFuelCooksOnlyOncePerTickAndDropsEverythingOnceOnClose() {
        var time = new AtomicLong(); var level = mock(Level.class); var manager = mock(RecipeManager.class);
        when(level.getGameTime()).thenAnswer(call -> time.get()); when(level.getRecipeManager()).thenReturn(manager);
        when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        var recipe = new RecipeHolder<>(ResourceLocation.fromNamespaceAndPath("test", "iron"), new SmeltingRecipe("", CookingBookCategory.MISC, Ingredient.of(Items.RAW_IRON), new ItemStack(Items.IRON_INGOT), 0, 3));
        when(manager.getRecipeFor(eq(RecipeType.SMELTING), any(SingleRecipeInput.class), eq(level))).thenReturn(Optional.of(recipe));
        // Vanilla fuel data maps are populated by resource reload, beyond this mocked Level fixture.
        var fuel = spy(new ItemStack(Items.COAL, 2)); when(fuel.getBurnTime(RecipeType.SMELTING)).thenReturn(1600);
        var furnace = new VirtualFurnace(); furnace.setItem(0, new ItemStack(Items.RAW_IRON, 2)); furnace.setItem(1, fuel);
        furnace.tick(level); furnace.tick(level); assertEquals(1, furnace.data.get(2)); assertEquals(1, furnace.getItem(1).getCount());
        time.incrementAndGet(); furnace.tick(level); time.incrementAndGet(); furnace.tick(level);
        assertTrue(furnace.getItem(2).is(Items.IRON_INGOT)); assertEquals(1, furnace.getItem(0).getCount());
        var player = mock(ServerPlayer.class);
        furnace.close(player); furnace.close(player); time.incrementAndGet(); furnace.tick(level);
        assertTrue(furnace.isEmpty()); assertEquals(0, furnace.data.get(0));
        verify(player, times(3)).drop(any(ItemStack.class), eq(false));
        verify(level, never()).setBlock(any(), any(), anyInt());
    }
    @Test void mismatchedOrFullOutputPreventsCookingAndFuelWaste() {
        var furnace = new VirtualFurnace(); furnace.setItem(0, new ItemStack(Items.RAW_IRON));
        furnace.setItem(2, new ItemStack(Items.GOLD_INGOT)); assertFalse(furnace.canCook(new ItemStack(Items.IRON_INGOT)));
        furnace.setItem(2, new ItemStack(Items.IRON_INGOT, 64)); assertFalse(furnace.canCook(new ItemStack(Items.IRON_INGOT)));
        furnace.setItem(2, ItemStack.EMPTY); assertTrue(furnace.canCook(new ItemStack(Items.IRON_INGOT)));
    }
}
