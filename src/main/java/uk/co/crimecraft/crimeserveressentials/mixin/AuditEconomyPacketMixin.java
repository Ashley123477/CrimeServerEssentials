package uk.co.crimecraft.crimeserveressentials.mixin;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.minecraft.server.level.ServerPlayer;
import java.util.concurrent.CompletableFuture;
import uk.co.crimecraft.crimeserveressentials.module.audit.*;

@Pseudo
@Mixin(targets={"com.ashley.ceconomy.packet.WalletDepositPacket","com.ashley.ceconomy.packet.WalletWithdrawPacket",
        "com.ashley.ceconomy.packet.BankDepositPacket","com.ashley.ceconomy.packet.BankWithdrawPacket",
        "com.ashley.ceconomy.packet.EnderBankDepositPacket","com.ashley.ceconomy.packet.EnderBankWithdrawPacket",
        "com.ashley.ceconomy.packet.TradingPostBulkTradePacket",
        "com.ashley.ceconomy.packet.TradingPostSetTradePriceC2SPacket","com.ashley.ceconomy.packet.TradingPostSetTradeAmountC2SPacket",
        "com.ashley.ceconomy.packet.TradingPostSetTradeStackC2SPacket","com.ashley.ceconomy.packet.TradingPostSetBuyModeC2SPacket"},remap=false)
public abstract class AuditEconomyPacketMixin {
    @WrapOperation(method="handle",at=@At(value="INVOKE",target="Lnet/neoforged/neoforge/network/handling/IPayloadContext;enqueueWork(Ljava/lang/Runnable;)Ljava/util/concurrent/CompletableFuture;"),remap=false)
    private CompletableFuture<Void> crimeserveressentials$packet(IPayloadContext context,Runnable task,Operation<CompletableFuture<Void>> original) {
        return original.call(context,(Runnable)() -> {
            if(!(context.player() instanceof ServerPlayer player) || AuditService.active()==null) { task.run(); return; }
            try(var scope=AuditContext.open(player,this.getClass().getSimpleName(),EconomyAudit.anchor(this,player))) {
                var pos=EconomyAudit.anchor(this,player);
                BlockSnapshot before=null;
                try { if(player.serverLevel().hasChunkAt(pos)) before=BlockSnapshot.capture(player.serverLevel(),pos); }
                catch(Exception failure) { AuditService.active().captureFailure(failure); }
                try { task.run(); }
                finally { try { if(before!=null && player.serverLevel().hasChunkAt(pos)) {
                    var after=BlockSnapshot.capture(player.serverLevel(),pos);
                    if(!before.equivalent(after)) AuditService.active().record(player,"economy_block",pos,
                            player.serverLevel().getBlockState(pos).getBlock().toString(),this.getClass().getSimpleName(),before.encode(),after.encode());
                } } catch(Exception failure) { AuditService.active().captureFailure(failure); } }
            }
        });
    }
}
