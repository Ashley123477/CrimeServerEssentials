package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/** Session-only furnace: no block entity, world block changes or persisted storage. */
public final class VirtualFurnace extends SimpleContainer {
    public final SimpleContainerData data = new SimpleContainerData(4);
    private final Set<RecipeHolder<?>> recipes = new HashSet<>();
    private RecipeHolder<SmeltingRecipe> previousRecipe;
    private float experience;
    private boolean closed;
    private long lastTick = Long.MIN_VALUE;
    public VirtualFurnace() { super(3); data.set(3, 200); }
    public void tick(Level level) {
        if (closed || lastTick == level.getGameTime()) return;
        lastTick = level.getGameTime();
        if (data.get(0) > 0) data.set(0, data.get(0) - 1);
        var input = new SingleRecipeInput(getItem(0));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, input, level).orElse(null);
        if (!java.util.Objects.equals(recipe, previousRecipe)) { data.set(2, 0); previousRecipe = recipe; }
        ItemStack result = recipe == null ? ItemStack.EMPTY : recipe.value().assemble(input, level.registryAccess());
        boolean canCook = canCook(result);
        data.set(3, recipe == null ? 200 : Math.max(1, recipe.value().getCookingTime()));
        if (data.get(0) == 0 && canCook) {
            var fuel = getItem(1);
            int burn = Math.max(0, fuel.getBurnTime(RecipeType.SMELTING));
            if (burn > 0) {
                data.set(0, burn); data.set(1, burn);
                ItemStack remainder = fuel.getCraftingRemainingItem();
                fuel.shrink(1);
                if (fuel.isEmpty()) setItem(1, remainder);
            }
        }
        if (canCook && data.get(0) > 0) {
            data.set(2, data.get(2) + 1);
            if (data.get(2) >= data.get(3)) {
                data.set(2, 0);
                if (getItem(2).isEmpty()) setItem(2, result.copy()); else getItem(2).grow(result.getCount());
                if (getItem(0).is(Blocks.WET_SPONGE.asItem()) && getItem(1).is(Items.BUCKET)) setItem(1, new ItemStack(Items.WATER_BUCKET));
                getItem(0).shrink(1);
                experience += recipe.value().getExperience(); recipes.add(recipe); setChanged();
            }
        } else data.set(2, canCook ? Math.max(0, data.get(2) - 2) : 0);
    }
    boolean canCook(ItemStack result) {
        var output = getItem(2);
        return !getItem(0).isEmpty() && !result.isEmpty() && result.getCount() <= result.getMaxStackSize()
                && (output.isEmpty() || ItemStack.isSameItemSameComponents(output, result)
                && output.getCount() + result.getCount() <= Math.min(getMaxStackSize(), output.getMaxStackSize()));
    }
    public void award(ServerPlayer player) {
        if (experience > 0) {
            int amount = (int) experience;
            if (player.getRandom().nextFloat() < experience - amount) amount++;
            player.giveExperiencePoints(amount); experience = 0;
        }
        if (!recipes.isEmpty()) { player.awardRecipes(recipes); recipes.clear(); }
    }
    public void close(ServerPlayer player) {
        if (closed) return;
        closed = true;
        for (int i = 0; i < 3; i++) {
            var stack = removeItemNoUpdate(i);
            if (!stack.isEmpty()) player.drop(stack, false);
        }
        award(player);
        for (int i = 0; i < 4; i++) data.set(i, 0);
    }
}
