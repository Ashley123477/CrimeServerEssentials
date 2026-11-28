package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.commands.CommandSourceStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.permission.QuestCommandAuthority;

@Mixin(CommandSourceStack.class)
public abstract class QuestCommandFeedbackMixin {
    @Inject(method = "sendFailure", at = @At("HEAD"))
    private void cse$rewardFailure(CallbackInfo ci) {
        QuestCommandAuthority.failed((CommandSourceStack) (Object) this);
    }
}
