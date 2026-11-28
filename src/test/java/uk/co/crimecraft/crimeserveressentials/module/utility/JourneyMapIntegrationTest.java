package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JourneyMapIntegrationTest {
    public static final class RadarEvent {
        final ServerPlayer viewer;final UUID remote;final String action;boolean visible=true,cancelled;
        RadarEvent(ServerPlayer viewer,UUID remote,String action){this.viewer=viewer;this.remote=remote;this.action=action;}
        public ServerPlayer getReceiver(){return viewer;}public UUID getRemoteId(){return remote;}public String getAction(){return action;}
        public void setVisible(boolean visible){this.visible=visible;}public void cancel(){cancelled=true;}
    }
    private void filter(String action,boolean expectedVisible)throws Exception{
        var viewer=mock(ServerPlayer.class);when(viewer.getUUID()).thenReturn(UUID.randomUUID());UUID remote=UUID.randomUUID();
        var hiddenField=PlayerState.class.getDeclaredField("HIDDEN");hiddenField.setAccessible(true);@SuppressWarnings("unchecked")var hidden=(Set<UUID>)hiddenField.get(null);hidden.add(remote);
        var saved=new HashMap<java.lang.reflect.Field,Object>();
        try{
            for(String name:List.of("receiver","remote","visible","cancel","action")){var field=JourneyMapIntegration.class.getDeclaredField(name);field.setAccessible(true);saved.put(field,field.get(null));String method=switch(name){case "receiver"->"getReceiver";case "remote"->"getRemoteId";case "visible"->"setVisible";case "action"->"getAction";default->"cancel";};field.set(null,name.equals("visible")?RadarEvent.class.getMethod(method,boolean.class):RadarEvent.class.getMethod(method));}
            var event=new RadarEvent(viewer,remote,action);var filter=JourneyMapIntegration.class.getDeclaredMethod("filter",Object.class);filter.setAccessible(true);filter.invoke(null,event);
            assertEquals(expectedVisible,event.visible);assertFalse(event.cancelled,"An invisible entry must remain to avoid JourneyMap 6.0.9's undecodable empty-list packet");
        }finally{hidden.remove(remote);for(var entry:saved.entrySet())entry.getKey().set(null,entry.getValue());}
    }
    @Test void hiddenUpdateIsInvisibleAndRetainedForValidPacketEncoding()throws Exception{filter("UPDATE",false);}
    @Test void removalIsNotFiltered()throws Exception{filter("REMOVE",true);}
    public static final class Dispatcher {int sent;public void sendPlayerLocationPacket(ServerPlayer viewer,List<?> locations){sent++;}}
    @Test void emptyRadarUpdatesAreSuppressedWhileNormalUpdatesAreDelivered(){
        var dispatcher=new Dispatcher();var viewer=mock(ServerPlayer.class);
        JourneyMapIntegration.sendLocations(dispatcher,viewer,List.of());assertEquals(0,dispatcher.sent);
        JourneyMapIntegration.sendLocations(dispatcher,viewer,List.of("visible player"));assertEquals(1,dispatcher.sent);
    }
}
