package uk.co.crimecraft.crimeserveressentials.mixin;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.protocol.status.ServerStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
@Mixin(MinecraftServer.class)
public abstract class HiddenStatusMixin {
    @Inject(method="buildServerStatus",at=@At("RETURN"),cancellable=true)
    private void cse$serverListDescription(CallbackInfoReturnable<ServerStatus> cir){
        cir.setReturnValue(uk.co.crimecraft.crimeserveressentials.presentation.ServerListService.decorate(cir.getReturnValue()));
    }

    @Inject(method="buildPlayerStatus",at=@At("RETURN"),cancellable=true)
    private void cse$hideStatus(CallbackInfoReturnable<ServerStatus.Players> cir){
        var original=cir.getReturnValue();var server=(MinecraftServer)(Object)this;
        int count=(int)server.getPlayerList().getPlayers().stream().filter(p->!PlayerState.vanished(p.getUUID())).count();
        cir.setReturnValue(new ServerStatus.Players(original.max(),count,original.sample().stream().filter(p->!PlayerState.vanished(p.getId())).toList()));
    }
}
