package uk.co.crimecraft.crimeserveressentials.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.*;
import uk.co.crimecraft.crimeserveressentials.module.audit.AuditContext;

@Mixin(ServerPlayerGameMode.class)
public abstract class AuditPlayerActionMixin {
    @Shadow protected ServerPlayer player;
    @WrapMethod(method="destroyBlock")
    private boolean crimeserveressentials$break(BlockPos pos,Operation<Boolean> original) {
        try(var scope=AuditContext.open(player,"break",pos)) { return original.call(pos); }
    }
    @WrapMethod(method="useItemOn")
    private InteractionResult crimeserveressentials$useOn(ServerPlayer player,Level level,ItemStack stack,InteractionHand hand,BlockHitResult hit,Operation<InteractionResult> original) {
        try(var scope=AuditContext.open(player,"place/interact",hit.getBlockPos())) { return original.call(player,level,stack,hand,hit); }
    }
    @WrapMethod(method="useItem")
    private InteractionResult crimeserveressentials$use(ServerPlayer player,Level level,ItemStack stack,InteractionHand hand,Operation<InteractionResult> original) {
        try(var scope=AuditContext.open(player,"use_item",player.blockPosition())) { return original.call(player,level,stack,hand); }
    }
}
