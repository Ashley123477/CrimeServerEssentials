package uk.co.crimecraft.crimeserveressentials.mixin;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.Coerce;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import uk.co.crimecraft.crimeserveressentials.module.audit.*;

/** CEconomy 1.0.23 moved successful ordinary trades out of the legacy compatibility methods. */
@Pseudo
@Mixin(targets="com.ashley.ceconomy.api.trade.OrdinaryTradeService",remap=false)
public abstract class AuditEconomyOrdinaryTradeMixin {
    @WrapMethod(method="trade",remap=false)
    private static String crimeserveressentials$ordinary(@Coerce Object post,Player player,int amount,Operation<String> original) {
        var audit=AuditService.active();
        if(!(player instanceof ServerPlayer serverPlayer) || audit==null) return original.call(post,player,amount);
        var quote=EconomyAudit.ordinaryTrade(post,amount);
        String cause=quote!=null && quote.sell()?"trade_sell":"trade_buy";
        try(var scope=AuditContext.open(serverPlayer,cause,((BlockEntity)post).getBlockPos())) {
            String error=original.call(post,player,amount);
            if(error==null) {
                if(quote!=null) EconomyAudit.successfulTrade(post,player,quote.stack(),quote.price(),quote.amount(),quote.sell());
                else audit.captureFailure(new IllegalStateException("Completed CEconomy trade had no readable audit receipt"));
            }
            return error;
        }
    }
}
