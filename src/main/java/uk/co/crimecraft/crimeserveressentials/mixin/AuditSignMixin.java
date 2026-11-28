package uk.co.crimecraft.crimeserveressentials.mixin;

import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.FilteredText;
import org.spongepowered.asm.mixin.Mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import uk.co.crimecraft.crimeserveressentials.module.audit.*;
import java.util.List;

@Mixin(SignBlockEntity.class)
public abstract class AuditSignMixin {
    @WrapMethod(method="updateSignText")
    private void crimeserveressentials$sign(Player player,boolean front,List<FilteredText> lines,Operation<Void> original) {
        if(player instanceof ServerPlayer p) {
            try(var scope=AuditContext.open(p,"sign_edit",((SignBlockEntity)(Object)this).getBlockPos())) { original.call(player,front,lines); }
        } else original.call(player,front,lines);
    }
}
