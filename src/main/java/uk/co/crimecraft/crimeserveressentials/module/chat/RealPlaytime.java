package uk.co.crimecraft.crimeserveressentials.module.chat;

import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.AdminData;

/** Online monotonic elapsed time, exported in vanilla-compatible 1/20-second units. */
public final class RealPlaytime {
    private static final DeferredRegister<ResourceLocation> STATS=DeferredRegister.create(Registries.CUSTOM_STAT,"crimeserveressentials");
    public static final DeferredHolder<ResourceLocation,ResourceLocation> REAL_PLAY_TIME=STATS.register("real_play_time",()->ResourceLocation.fromNamespaceAndPath("crimeserveressentials","real_play_time"));
    private final Map<UUID,Clock> sessions=new HashMap<>();
    private static final String KEY="realPlaytimeMillis";
    public static void registerStat(IEventBus bus){
        STATS.register(bus);bus.addListener((FMLCommonSetupEvent e)->e.enqueueWork(()->Stats.CUSTOM.get(REAL_PLAY_TIME.get(),StatFormatter.TIME)));
    }
    static final class Clock {
        long millis,last,remainder;
        Clock(long millis,long now){this.millis=Math.max(0,millis);last=now;}
        long advance(long now){
            long elapsed=now-last;last=now;if(elapsed<=0)return millis;
            long whole=elapsed/1_000_000L;remainder+=elapsed%1_000_000L;
            whole+=remainder/1_000_000L;remainder%=1_000_000L;
            millis=whole>Long.MAX_VALUE-millis?Long.MAX_VALUE:millis+whole;return millis;
        }
        int units(){return (int)Math.min(Integer.MAX_VALUE,millis/50L);}
    }
    private void join(ServerPlayer p){
        if(p instanceof FakePlayer)return;
        var owner=AdminData.get(p.getServer()).player(p.getUUID());
        // Historical tick data cannot reveal historic TPS. Import once at the nominal 20 TPS.
        long baseline=owner.contains(KEY)?owner.getLong(KEY):Math.max(0L,p.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)))*50L;
        sessions.put(p.getUUID(),new Clock(baseline,System.nanoTime()));sample(p);
    }
    private void sample(ServerPlayer p){
        var clock=sessions.get(p.getUUID());if(clock==null)return;
        var data=AdminData.get(p.getServer());data.player(p.getUUID()).putLong(KEY,clock.advance(System.nanoTime()));data.setDirty();
        var stat=Stats.CUSTOM.get(REAL_PLAY_TIME.get(),StatFormatter.TIME);
        if(p.getStats().getValue(stat)!=clock.units())p.getStats().setValue(p,stat,clock.units());
    }
    public void registerEvents(IEventBus bus){
        bus.addListener((ServerAboutToStartEvent e)->sessions.clear());
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer p)join(p);});
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sample(p);sessions.remove(e.getEntity().getUUID());});
        bus.addListener((ServerTickEvent.Post e)->{for(var p:e.getServer().getPlayerList().getPlayers())sample(p);});
        bus.addListener((ServerStoppingEvent e)->{for(var p:e.getServer().getPlayerList().getPlayers())sample(p);sessions.clear();});
    }
}
