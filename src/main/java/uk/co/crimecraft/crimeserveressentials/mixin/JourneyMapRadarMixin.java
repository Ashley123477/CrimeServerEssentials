package uk.co.crimecraft.crimeserveressentials.mixin;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
import uk.co.crimecraft.crimeserveressentials.module.utility.JourneyMapIntegration;
/** JourneyMap's API cancellation omits coordinates but still emits a UUID entry.
 * Suppress that entry too, so radar updates do not disclose hidden player presence.
 */
@Pseudo
@Mixin(targets="journeymap.common.events.ServerEventHandler",remap=false)
public abstract class JourneyMapRadarMixin {
    @Redirect(method="sendPlayerTrackingData",at=@At(value="INVOKE",target="Ljava/util/List;add(Ljava/lang/Object;)Z"),remap=false)
    private boolean cse$locations(List<Object> locations,Object location,ServerPlayer receiver,boolean op){
        try{
            var id=(java.util.UUID)location.getClass().getMethod("getUniqueId").invoke(location);
            return !PlayerState.hidden(id,receiver.getUUID())&&locations.add(location);
        }catch(ReflectiveOperationException failure){throw new IllegalStateException("Cannot filter JourneyMap radar player list",failure);}
    }
    @Redirect(method="sendPlayerTrackingData",at=@At(value="INVOKE",target="Ljourneymap/common/network/dispatch/NetworkDispatcher;sendPlayerLocationPacket(Lnet/minecraft/server/level/ServerPlayer;Ljava/util/List;)V"),remap=false)
    private void cse$nonemptyRadar(@Coerce Object dispatcher,ServerPlayer receiver,List<?> locations){
        JourneyMapIntegration.sendLocations(dispatcher,receiver,locations);
    }
}
