package uk.co.crimecraft.crimeserveressentials.licence;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import uk.co.crimecraft.crimeserveressentials.api.licence.LicenceApi;

public final class LicenceHooks {
    private LicenceHooks() {}
    public static boolean blockTick(BlockEntity block) {
        if (!LicenceApi.active(LicenceApi.BLOCK_TICK)) return true;
        if (!(block.getLevel() instanceof ServerLevel level)) return true;
        var machine = BuiltInRegistries.BLOCK.getKey(block.getBlockState().getBlock());
        if (!LicenceApi.mayApply(LicenceApi.BLOCK_TICK, machine)) return true;
        return LicenceApi.check(LicenceApi.Process.single(level, LicenceApi.BLOCK_TICK, machine,
                block.getBlockPos(), List.of(), List.of())).allowed();
    }
}
