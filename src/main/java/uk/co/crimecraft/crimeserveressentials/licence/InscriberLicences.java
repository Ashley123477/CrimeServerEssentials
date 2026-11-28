package uk.co.crimecraft.crimeserveressentials.licence;

import appeng.blockentity.misc.InscriberBlockEntity;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import uk.co.crimecraft.crimeserveressentials.api.licence.LicenceApi;

/** Optional AE2 adapter; all inventory and recipe selection stays native. */
public final class InscriberLicences {
    private InscriberLicences() {}
    public static LicenceApi.Decision check(InscriberBlockEntity machine) {
        if (!(machine.getLevel() instanceof ServerLevel level)) return LicenceApi.Decision.allow();
        var id = BuiltInRegistries.BLOCK.getKey(machine.getBlockState().getBlock());
        if (!LicenceApi.mayApply(LicenceApi.INSCRIBER, id)) return LicenceApi.Decision.allow();
        var inventory = machine.getInternalInventory();
        var inputs = new ArrayList<ItemStack>(3);
        // Combined inventory: top press, bottom press, raw input, finished output.
        for (int slot = 0; slot < 3; slot++) inputs.add(inventory.getStackInSlot(slot));
        var task = machine.getTask();
        return LicenceApi.check(LicenceApi.Process.single(level, LicenceApi.INSCRIBER,
                id, machine.getBlockPos(), inputs,
                task == null ? List.of() : List.of(task.getResultItem())));
    }
}
