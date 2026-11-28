package uk.co.crimecraft.crimeserveressentials.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.inventory.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import uk.co.crimecraft.crimeserveressentials.module.audit.*;
import java.util.*;

@Mixin(AbstractContainerMenu.class)
public abstract class AuditContainerMixin {
    @WrapMethod(method="clicked")
    private void crimeserveressentials$click(int slot,int button,ClickType type,Player player,Operation<Void> original) {
        if(!(player instanceof ServerPlayer p) || !AuditService.tracking(p.level())) { original.call(slot,button,type,player); return; }
        var menu=(AbstractContainerMenu)(Object)this;
        var before=new ArrayList<String>();
        String cursor;
        try {
            if(menu.slots.size()>20000) throw new IllegalStateException("Oversized modded menu");
            for(var s:menu.slots) before.add(AuditService.item(s.getItem(),p.serverLevel()));
            cursor=AuditService.item(menu.getCarried(),p.serverLevel());
        } catch(Exception failure) {
            AuditService.active().captureFailure(failure);
            try(var scope=AuditContext.open(p,"container_click",p.blockPosition())) { original.call(slot,button,type,player); }
            return;
        }
        try(var scope=AuditContext.open(p,"container_click",p.blockPosition())) {
            try { original.call(slot,button,type,player); }
            finally { try {
            for(int i=0;i<menu.slots.size() && i<before.size();i++) {
                var s=menu.slots.get(i); String after=AuditService.item(s.getItem(),p.serverLevel());
                if(!before.get(i).equals(after)) {
                    var pos=s.container instanceof net.minecraft.world.level.block.entity.BlockEntity be?be.getBlockPos():p.blockPosition();
                    AuditService.active().record(p,s.container==p.getInventory()?"inventory_slot":"container_slot",pos,
                            menu.getClass().getName(),"slot="+i+"; click="+type,before.get(i),after);
                }
            }
            String after=AuditService.item(menu.getCarried(),p.serverLevel());
            if(!cursor.equals(after)) AuditService.active().record(p,"cursor",p.blockPosition(),menu.getClass().getName(),"click="+type,cursor,after);
            } catch(Exception failure) { AuditService.active().captureFailure(failure); } }
        }
    }
}
