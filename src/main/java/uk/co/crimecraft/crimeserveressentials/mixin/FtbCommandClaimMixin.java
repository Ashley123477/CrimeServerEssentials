package uk.co.crimecraft.crimeserveressentials.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.reward.CommandReward;
import dev.ftb.mods.ftbquests.quest.reward.Reward;
import dev.ftb.mods.ftbquests.util.QuestKey;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import uk.co.crimecraft.crimeserveressentials.permission.QuestRewardClaims;

@Pseudo
@Mixin(targets = "dev.ftb.mods.ftbquests.quest.TeamData", remap = false)
public abstract class FtbCommandClaimMixin {
    @Unique private Set<QuestKey> cse$pendingClaims;
    @Unique private QuestKey cse$committingClaim;

    @Unique private boolean cse$isReservedCommit(UUID player, Reward reward) {
        return cse$committingClaim != null && cse$committingClaim.equals(QuestKey.forReward(player, reward));
    }

    // Eligibility was checked when this exact claim was reserved. A command may lock its own
    // team before finishing; that must not discard its executed claim and permit redelivery.
    @ModifyExpressionValue(method = "markRewardAsClaimed", at = @At(value = "FIELD",
            target = "Ldev/ftb/mods/ftbquests/quest/TeamData;locked:Z"))
    private boolean cse$commitPreviouslyEligibleLockedClaim(boolean locked, UUID player, Reward reward, long time) {
        return locked && !cse$isReservedCommit(player, reward);
    }

    @ModifyExpressionValue(method = "markRewardAsClaimed", at = @At(value = "INVOKE",
            target = "Ldev/ftb/mods/ftbquests/quest/TeamData;isRewardBlocked(Ldev/ftb/mods/ftbquests/quest/reward/Reward;)Z"))
    private boolean cse$commitPreviouslyEligibleBlockedClaim(boolean blocked, UUID player, Reward reward, long time) {
        return blocked && !cse$isReservedCommit(player, reward);
    }

    @WrapMethod(method = "claimReward(Lnet/minecraft/server/level/ServerPlayer;Ldev/ftb/mods/ftbquests/quest/reward/Reward;ZJ)V")
    private void cse$commitExecutedReward(ServerPlayer player, Reward reward, boolean notify,
            long time, Operation<Void> original) {
        if (!(reward instanceof CommandReward)) { original.call(player, reward, notify, time); return; }
        var team = (TeamData) (Object) this;
        // Mirror the native mark method's eligibility checks without resetting repeatable progress yet.
        if (team.isLocked() || team.isRewardBlocked(reward) || team.isRewardClaimed(player.getUUID(), reward)) return;
        if (cse$pendingClaims == null) cse$pendingClaims = new HashSet<>();
        var key = QuestKey.forReward(player.getUUID(), reward);
        if (!cse$pendingClaims.add(key)) return;
        // FTB .37 gates claims through its cancellable pre-claim event before executing the reward.
        QuestRewardClaims.claim(() -> reward.tryClaim(player, notify),
                () -> {
                    var previous = cse$committingClaim;
                    cse$committingClaim = key;
                    try { team.markRewardAsClaimed(player.getUUID(), reward, time); }
                    finally { cse$committingClaim = previous; }
                },
                () -> player.sendSystemMessage(Component.literal("Quest command did not execute. The reward is still available; ask an administrator to check its command and permission level.")),
                () -> player.sendSystemMessage(Component.literal("Quest command reported an error after execution began. Its claim was retained to prevent duplicate rewards; ask an administrator to check the result.")),
                () -> cse$pendingClaims.remove(key));
    }
}
