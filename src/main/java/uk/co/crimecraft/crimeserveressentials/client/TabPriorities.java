package uk.co.crimecraft.crimeserveressentials.client;

import java.util.*;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import uk.co.crimecraft.crimeserveressentials.presentation.TabPriorityPayload;

public final class TabPriorities {
    private static final Map<UUID,Integer> VALUES=new HashMap<>();
    private TabPriorities() {}
    public static void receive(TabPriorityPayload payload){VALUES.clear();for(var entry:payload.entries())VALUES.put(entry.player(),entry.priority());}
    public static void registerEvents(IEventBus bus){bus.addListener((ClientPlayerNetworkEvent.LoggingOut event)->VALUES.clear());}
    public static Comparator<PlayerInfo> comparator(Comparator<PlayerInfo> vanilla){
        return VALUES.isEmpty()?vanilla:Comparator.<PlayerInfo>comparingInt(p->VALUES.getOrDefault(p.getProfile().getId(),0)).reversed().thenComparing(vanilla);
    }
}
