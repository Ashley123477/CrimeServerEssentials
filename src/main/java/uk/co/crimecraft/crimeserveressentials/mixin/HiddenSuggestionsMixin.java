package uk.co.crimecraft.crimeserveressentials.mixin;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
@Mixin(CommandSourceStack.class)
public abstract class HiddenSuggestionsMixin {
    @Inject(method="getOnlinePlayerNames",at=@At("RETURN"),cancellable=true)
    private void cse$hide(CallbackInfoReturnable<Collection<String>> cir){var source=(CommandSourceStack)(Object)this;
        cir.setReturnValue(source.getServer().getPlayerList().getPlayers().stream().filter(p->!PlayerState.hiddenFrom(p,source.getEntity())).map(p->p.getGameProfile().getName()).toList());}
}
