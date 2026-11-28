package uk.co.crimecraft.crimeserveressentials.presentation;

import java.util.*;
import net.minecraft.network.chat.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.module.chat.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.*;

/** Vanilla tab packets, contextual metadata, and viewer-specific counts that respect vanish. */
public final class TabListService {
    private final uk.co.crimecraft.crimeserveressentials.permission.PermissionService permissions;
    private final Map<UUID,List<TabPriorityPayload.Entry>> priorities=new HashMap<>();
    public TabListService(uk.co.crimecraft.crimeserveressentials.permission.PermissionService permissions){this.permissions=permissions;}
    private final Map<UUID,Component> names=new HashMap<>();
    private final Set<UUID> styled=new HashSet<>();
    Component name(ServerPlayer player){
        var chat=ChatModule.activeService();
        if(chat!=null)return chat.tabName(player);
        var name=Component.empty();
        if(uk.co.crimecraft.crimeserveressentials.module.afk.ManualAfkService.away(player))name.append(afkBadge()).append(" ");
        return name.append(text(player.getGameProfile().getName(),TEXT));
    }
    public static int visibleCount(List<ServerPlayer> players,ServerPlayer viewer){return (int)players.stream().filter(p->!PlayerState.hiddenFrom(p,viewer)).count();}
    public static MutableComponent header(String brand,String subtitle,int online,int maximum){
        return Component.literal("\n").append(StyledText.parse(brand,true,true).withStyle(s->s.withBold(true)))
            .append(text("\n"+subtitle,CYAN)).append(text("\n\n",TEXT))
            .append(text("ONLINE  ",ACCENT)).append(text(online+" / "+maximum,TEXT)).append(text("\n",TEXT));
    }
    public static MutableComponent footer(String community,int latency,double tickMs){
        double tps=Math.min(20,1000/Math.max(.001,tickMs));
        return text("\n",TEXT).append(text("PING  ",CYAN)).append(text(Math.max(0,latency)+" ms",TEXT))
            .append(text("\nSERVER HEALTH\n",CYAN)).append(text(String.format(Locale.ROOT,"%.1f TPS (est.)",tps),tps>=18?GREEN:tps>=15?AMBER:RED))
            .append(text("   •   ",MUTED)).append(text(String.format(Locale.ROOT,"%.1f MSPT",tickMs),tickMs<40?GREEN:tickMs<=50?AMBER:RED))
            .append(text("\n"+community+"\n",MUTED));
    }
    public void register(IEventBus bus){
        bus.addListener((PlayerEvent.TabListNameFormat event)->{
            if(EssentialsConfig.TAB_LIST_ENABLED.get()&&event.getEntity() instanceof ServerPlayer player)event.setDisplayName(name(player));
        });
        bus.addListener((ServerTickEvent.Post event)->{if(event.getServer().getTickCount()%20==0)tick(event.getServer());});
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event)->{names.remove(event.getEntity().getUUID());styled.remove(event.getEntity().getUUID());priorities.remove(event.getEntity().getUUID());});
        bus.addListener((ServerStoppedEvent event)->{names.clear();styled.clear();priorities.clear();});
    }
    private void tick(MinecraftServer server){
        var players=server.getPlayerList().getPlayers();
        var weights=new HashMap<UUID,Integer>();if(EssentialsConfig.TAB_LIST_ENABLED.get())for(var player:players)weights.put(player.getUUID(),permissions.tabPriority(player));
        for(var player:players){
            if(!EssentialsConfig.TAB_LIST_ENABLED.get()){
                if(styled.remove(player.getUUID())){names.remove(player.getUUID());player.refreshTabListName();player.setTabListHeaderFooter(Component.empty(),Component.empty());}
                syncPriorities(player,List.of());
                continue;
            }
            styled.add(player.getUUID());var next=name(player);
            syncPriorities(player,players.stream().filter(p->!PlayerState.hiddenFrom(p,player))
                    .sorted(Comparator.<ServerPlayer>comparingInt(p->weights.get(p.getUUID())).reversed().thenComparing(p->p.getGameProfile().getName()))
                    .limit(TabPriorityPayload.MAX_ENTRIES).map(p->new TabPriorityPayload.Entry(p.getUUID(),weights.get(p.getUUID()))).toList());
            if(!next.equals(names.put(player.getUUID(),next)))player.refreshTabListName();
            player.setTabListHeaderFooter(header(EssentialsConfig.TAB_SERVER_NAME.get(),EssentialsConfig.TAB_SUBTITLE.get(),visibleCount(players,player),server.getMaxPlayers()),
                footer(EssentialsConfig.TAB_FOOTER.get(),player.connection.latency(),server.getAverageTickTimeNanos()/1e6));
        }
    }
    private void syncPriorities(ServerPlayer viewer,List<TabPriorityPayload.Entry> entries){
        if(!viewer.connection.hasChannel(TabPriorityPayload.TYPE))return;
        if(!entries.equals(priorities.put(viewer.getUUID(),entries)))net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(viewer,new TabPriorityPayload(entries));
    }
}
