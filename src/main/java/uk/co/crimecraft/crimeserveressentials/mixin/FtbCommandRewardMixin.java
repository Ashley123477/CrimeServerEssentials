package uk.co.crimecraft.crimeserveressentials.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import uk.co.crimecraft.crimeserveressentials.permission.QuestCommandAuthority;
import uk.co.crimecraft.crimeserveressentials.permission.QuestRewardClaims;

@Pseudo
@Mixin(targets = "dev.ftb.mods.ftbquests.quest.reward.CommandReward", remap = false)
public abstract class FtbCommandRewardMixin {
    @WrapOperation(method = "claim", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/commands/Commands;performPrefixedCommand(Lnet/minecraft/commands/CommandSourceStack;Ljava/lang/String;)V"))
    private void cse$questCommand(Commands commands, CommandSourceStack source, String input, Operation<Void> original) {
        QuestCommandAuthority.dispatch(source, reward -> original.call(commands, reward, input));
    }

    @WrapOperation(method = "claim", at = @At(value = "INVOKE",
            target = "Ldev/architectury/networking/NetworkManager;sendToPlayer(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V"))
    private void cse$notifyExecutedReward(ServerPlayer player, CustomPacketPayload packet, Operation<Void> original) {
        QuestRewardClaims.notifyClaim(() -> original.call(player, packet));
    }
}
