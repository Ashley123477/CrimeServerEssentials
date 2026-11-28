package uk.co.crimecraft.crimeserveressentials.module.chat;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import uk.co.crimecraft.crimeserveressentials.module.utility.AdminData;

/** Only the trusted FTB reward calls enqueue; this exposes no command or client packet. */
public final class QuestTagGrants {
    private static final Set<UUID> busy=new HashSet<>();
    private static long generation;
    static boolean valid(String tag){return tag!=null&&tag.matches("[a-z0-9][a-z0-9_-]{0,47}");}
    public static void enqueue(ServerPlayer player,String tag){
        if(!valid(tag))throw new IllegalArgumentException("Invalid quest tag ID: "+tag);
        var data=AdminData.get(player.getServer());var owner=data.player(player.getUUID());var pending=owner.getCompound("pendingQuestTags");
        pending.putBoolean(tag,true);owner.put("pendingQuestTags",pending);data.setDirty();apply(player);
    }
    private static void apply(ServerPlayer p){
        var server=p.getServer();var data=AdminData.get(server);var owner=data.player(p.getUUID());
        var pending=owner.getCompound("pendingQuestTags");var tags=Set.copyOf(pending.getAllKeys());if(tags.isEmpty()||!busy.add(p.getUUID()))return;
        long run=generation;
        try{
            net.luckperms.api.LuckPermsProvider.get().getUserManager().modifyUser(p.getUUID(),user->{
                for(String tag:tags)if(valid(tag))user.data().add(net.luckperms.api.node.Node.builder("crimeserveressentials.tags."+tag).value(true).build());
            }).whenComplete((ignored,failure)->server.execute(()->{
                if(run!=generation)return;
                busy.remove(p.getUUID());
                if(failure!=null){com.mojang.logging.LogUtils.getLogger().error("Quest tag grant failed for {}; retrying while online",p.getUUID(),failure);return;}
                var current=owner.getCompound("pendingQuestTags");for(String tag:tags)current.remove(tag);owner.put("pendingQuestTags",current);data.setDirty();
            }));
        }catch(RuntimeException unavailable){busy.remove(p.getUUID());com.mojang.logging.LogUtils.getLogger().warn("LuckPerms unavailable for quest tag grant; saved for retry");}
    }
    public static void registerEvents(IEventBus bus){
        bus.addListener((ServerTickEvent.Post e)->{if(e.getServer().getTickCount()%200==0)for(var p:e.getServer().getPlayerList().getPlayers())apply(p);});
        bus.addListener((ServerStoppingEvent e)->{generation++;busy.clear();});
    }
}
