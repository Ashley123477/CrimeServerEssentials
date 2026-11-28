package uk.co.crimecraft.crimeserveressentials.mixin;

import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import uk.co.crimecraft.crimeserveressentials.module.audit.EconomyAudit;
import uk.co.crimecraft.crimeserveressentials.module.audit.AuditContext;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

@Pseudo
@Mixin(targets="com.ashley.ceconomy.api.general.TradeHelper",remap=false)
public abstract class AuditEconomyTradeMixin {
    @WrapMethod(method="handleSell",remap=false)
    private static void crimeserveressentials$sellContext(@Coerce Object post,ItemStack stack,long price,int count,Player player,@Coerce Object wallet,Operation<Void> original) {
        if(player instanceof net.minecraft.server.level.ServerPlayer p) {
            try(var scope=AuditContext.open(p,"trade_sell",((net.minecraft.world.level.block.entity.BlockEntity)post).getBlockPos())) { original.call(post,stack,price,count,player,wallet); }
        } else original.call(post,stack,price,count,player,wallet);
    }
    @WrapMethod(method="handlePurchase",remap=false)
    private static void crimeserveressentials$buyContext(@Coerce Object post,ItemStack stack,long price,int count,Player player,@Coerce Object wallet,Operation<Void> original) {
        if(player instanceof net.minecraft.server.level.ServerPlayer p) {
            try(var scope=AuditContext.open(p,"trade_buy",((net.minecraft.world.level.block.entity.BlockEntity)post).getBlockPos())) { original.call(post,stack,price,count,player,wallet); }
        } else original.call(post,stack,price,count,player,wallet);
    }
    // Legacy CEconomy posts events here; 1.0.23 delegates to the separately audited ordinary service.
    @Inject(method="handleSell",at=@At(value="INVOKE",target="Lnet/neoforged/bus/api/IEventBus;post(Lnet/neoforged/bus/api/Event;)Lnet/neoforged/bus/api/Event;",shift=At.Shift.AFTER),remap=false,require=0)
    private static void crimeserveressentials$sell(@Coerce Object post,ItemStack stack,long price,int count,Player player,@Coerce Object wallet,CallbackInfo ci) {
        EconomyAudit.successfulTrade(post,player,stack,price,count,true);
    }
    @Inject(method="handlePurchase",at=@At(value="INVOKE",target="Lnet/neoforged/bus/api/IEventBus;post(Lnet/neoforged/bus/api/Event;)Lnet/neoforged/bus/api/Event;",shift=At.Shift.AFTER),remap=false,require=0)
    private static void crimeserveressentials$buy(@Coerce Object post,ItemStack stack,long price,int count,Player player,@Coerce Object wallet,CallbackInfo ci) {
        EconomyAudit.successfulTrade(post,player,stack,price,count,false);
    }
}

