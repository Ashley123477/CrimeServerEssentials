package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.commands.execution.ExecutionContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.permission.QuestCommandAuthority;

/** Revoke reward tickets on successful, failed, cancelled and chain-limited execution alike. */
@Mixin(ExecutionContext.class)
public abstract class QuestCommandQueueMixin {
    @Inject(method = "close", at = @At("HEAD"))
    private void cse$closeQuestCommands(CallbackInfo callback) {
        QuestCommandAuthority.close((ExecutionContext<?>) (Object) this);
    }
}
