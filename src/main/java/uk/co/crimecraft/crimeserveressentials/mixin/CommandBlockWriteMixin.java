package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BaseCommandBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.permission.CommandGate;

/**
 * Granted players run commands such as setblock/data at a raised level, which would let them write command-block
 * text that later runs as trusted automation. Command text written by an untrusted player command is dropped.
 * Blocks read from disk have no level yet and are never touched.
 */
@Mixin(BaseCommandBlock.class)
public abstract class CommandBlockWriteMixin {
    @Shadow public abstract ServerLevel getLevel();
    @Shadow public abstract void setCommand(String command);
    @Shadow public abstract String getCommand();

    @Inject(method = "load", at = @At("TAIL"))
    private void cse$dropUntrustedCommand(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        var level = getLevel();
        if (level == null || getCommand().isEmpty() || !CommandGate.untrustedCommandBlockWrite(level.getServer())) return;
        com.mojang.logging.LogUtils.getLogger().warn("Cleared command-block command written by a player command without creative OP: {}", getCommand());
        setCommand("");
    }
}
