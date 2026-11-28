package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Optional JourneyMap v2 integration, verified against NeoForge 1.21.1 JourneyMap 6.0.9.
 * Only loads its API when installed. No JourneyMap classes are bundled or client classloaded.
 */
public final class JourneyMapIntegration {
    private static Method receiver, remote, visible, cancel, action;
    private static Method send; private static Object network; private static java.lang.reflect.Constructor<?> removal;
    private static Object radarEvent;
    private static final String ID="crimeserveressentials:vanish";
    private static final CustomPacketPayload.Type<CustomPacketPayload> REMOVE = new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("journeymap","remove_player"));
    private JourneyMapIntegration(){}
    public static void start(){
        if(!net.neoforged.fml.ModList.get().isLoaded("journeymap"))return;
        try{
            var eventType=Class.forName("journeymap.api.v2.server.event.PlayerRadarUpdateEvent");
            receiver=eventType.getMethod("getReceiver");remote=eventType.getMethod("getRemoteId");visible=eventType.getMethod("setVisible",boolean.class);cancel=eventType.getMethod("cancel");action=eventType.getMethod("getAction");
            var events=Class.forName("journeymap.api.v2.common.event.ServerEventRegistry");radarEvent=events.getField("PLAYER_RADAR_UPDATE_EVENT").get(null);
            Class.forName("journeymap.api.v2.common.event.impl.Event").getMethod("subscribe",Object.class,String.class,Consumer.class).invoke(radarEvent,JourneyMapIntegration.class,ID,(Consumer<Object>)JourneyMapIntegration::filter);
            var netType=Class.forName("commonnetwork.api.Network");network=netType.getMethod("getNetworkHandler").invoke(null);
            send=Class.forName("commonnetwork.api.NetworkHandler").getMethod("sendToClient",Object.class,ServerPlayer.class);
            removal=Class.forName("journeymap.common.network.packets.RemovePlayerPacket").getConstructor(UUID.class);
            com.mojang.logging.LogUtils.getLogger().info("JourneyMap v2 vanish radar integration enabled.");
        }catch(ReflectiveOperationException | LinkageError failure){throw new IllegalStateException("JourneyMap is installed but its vanish integration is incompatible; refusing to start with unfiltered global radar.",failure);}
    }
    private static void filter(Object event){
        try{
            var viewer=(ServerPlayer)receiver.invoke(event);var id=(UUID)remote.invoke(event);
            // Never cancel REMOVE: it must reach clients and discard stale markers.
            if(action.invoke(event).toString().equals("UPDATE")&&PlayerState.hidden(id,viewer.getUUID())){
                visible.invoke(event,false);
                // The radar mixin also omits hidden UUID entries and suppresses empty lists.
            }
        }catch(ReflectiveOperationException failure){throw new IllegalStateException("JourneyMap radar filter failed",failure);}
    }
    public static void remove(ServerPlayer viewer,UUID id){
        if(removal==null||!viewer.connection.hasChannel(REMOVE))return;
        try{send.invoke(network,removal.newInstance(id),viewer);}catch(ReflectiveOperationException failure){throw new IllegalStateException("JourneyMap cached player removal failed",failure);}
    }
    public static void sendLocations(Object dispatcher,ServerPlayer viewer,java.util.List<?> locations){
        // JourneyMap 6.0.9's reader skips a one-byte zero-length list, leaving an
        // unread byte that disconnects the client. Removal packets clear cached markers.
        if(locations.isEmpty())return;
        try{dispatcher.getClass().getMethod("sendPlayerLocationPacket",ServerPlayer.class,java.util.List.class).invoke(dispatcher,viewer,locations);}
        catch(ReflectiveOperationException failure){throw new IllegalStateException("JourneyMap radar delivery failed",failure);}
    }
    public static void stop(){
        if(radarEvent!=null)try{Class.forName("journeymap.api.v2.common.event.impl.Event").getMethod("unsubscribe",Object.class,String.class).invoke(radarEvent,JourneyMapIntegration.class,ID);}catch(ReflectiveOperationException failure){com.mojang.logging.LogUtils.getLogger().warn("Could not unsubscribe JourneyMap radar integration",failure);}
        radarEvent=null;removal=null;network=null;send=null;
    }
}
