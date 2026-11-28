package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import uk.co.crimecraft.crimeserveressentials.module.audit.*;

@Mixin(Player.class)
public abstract class AuditItemDropMixin {
    @Inject(method="drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;",at=@At("RETURN"))
    private void crimeserveressentials$drop(ItemStack stack,boolean random,boolean retain,CallbackInfoReturnable<ItemEntity> result) {
        if((Object)this instanceof ServerPlayer player && result.getReturnValue()!=null && AuditService.active()!=null) {
            try { AuditService.active().record(player,"item_drop",result.getReturnValue().blockPosition(),stack.getItem().toString(),
                    "count="+stack.getCount(),"",AuditService.item(stack,player.serverLevel())); }
            catch(Exception failure) { AuditService.active().captureFailure(failure); }
        }
    }
}
