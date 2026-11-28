package uk.co.crimecraft.crimeserveressentials.module.utility;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.*;
import java.lang.management.ManagementFactory;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import static uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.*;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.*;

/** Bounded, on-demand wall-clock timings. Never forces GC or claims a complete profiler. */
public final class Diagnostics {
    private static Diagnostics active;
    private final PermissionService permissions;private final BooleanSupplier enabled;
    private final Map<String,Long> timings=new HashMap<>();private final Map<String,Integer> calls=new HashMap<>();
    private CommandSourceStack requester;private long until;private long started;private long gcBefore;private long gcTimeBefore;private int ticks;
    public Diagnostics(PermissionService permissions,BooleanSupplier enabled){this.permissions=permissions;this.enabled=enabled;active=this;}
    public static long start(){return active!=null&&active.requester!=null?System.nanoTime():0;}
    public static void entity(Entity entity,long start){if(start!=0&&active!=null)active.record("entity "+BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType())+" in "+entity.level().dimension().location()+" @ "+entity.blockPosition().toShortString(),System.nanoTime()-start);}
    public static void block(BlockEntity entity,long start){if(start!=0&&active!=null&&entity.getLevel()!=null)active.record("block "+BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType())+" in "+entity.getLevel().dimension().location()+" @ "+entity.getBlockPos().toShortString(),System.nanoTime()-start);}
    private void record(String key,long nanos){if(timings.size()>=4096&&!timings.containsKey(key))key="other (sample limit)";timings.merge(key,nanos,Long::sum);calls.merge(key,1,Integer::sum);}
    private boolean has(CommandSourceStack s,String node){return enabled.getAsBoolean()&&permissions.has(s,Permissions.PREFIX+node);}
    public void register(CommandDispatcher<CommandSourceStack> dispatcher){for(String name:List.of("gc","lag"))dispatcher.register(Commands.literal(name).requires(s->has(s,"lag"))
            .executes(c->report(c.getSource())).then(Commands.literal("profile").requires(s->has(s,"lag.profile"))
                    .executes(c->profile(c.getSource(),10)).then(Commands.argument("seconds",IntegerArgumentType.integer(5,60)).executes(c->profile(c.getSource(),IntegerArgumentType.getInteger(c,"seconds"))))));}
    int report(CommandSourceStack source)throws CommandSyntaxException{
        if(!has(source,"lag"))throw CommandSupport.error("You do not have permission to do that.");var server=source.getServer();double average=server.getAverageTickTimeNanos()/1e6;long[] times=Arrays.stream(server.getTickTimesNanos()).filter(n->n>0).sorted().toArray();
        long p95=times.length==0?0:times[Math.min(times.length-1,(int)Math.ceil(times.length*.95)-1)];var runtime=Runtime.getRuntime();
        double capacity=Math.min(20,1000/Math.max(.001,average));int color=average<=50?GREEN:average<=66.7?AMBER:RED;
        send(source,title("Performance",average<=50?"SERVER HEALTH • HEALTHY":average<=66.7?"SERVER HEALTH • UNDER LOAD":"SERVER HEALTH • OVERLOADED"));
        send(source,row("Tick capacity",String.format(Locale.ROOT,"%.1f / 20 TPS",capacity),color));
        send(source,row("Tick time",String.format(Locale.ROOT,"%.1f ms average   •   %.1f ms p95",average,p95/1e6),color));
        send(source,row("Memory",String.format(Locale.ROOT,"%,d / %,d MB used",(runtime.totalMemory()-runtime.freeMemory())/1048576,runtime.maxMemory()/1048576),TEXT));
        for(var level:server.getAllLevels()){long[] sample=server.getTickTime(level.dimension());double mean=sample==null?0:Arrays.stream(sample).filter(n->n>0).average().orElse(0)/1e6;long entities=java.util.stream.StreamSupport.stream(level.getEntities().getAll().spliterator(),false).count();
            send(source,row(dimension(level.dimension().location().toString()),String.format(Locale.ROOT,"%,d chunks   •   %,d entities   •   %.1f ms/tick",level.getChunkSource().getLoadedChunksCount(),entities,mean),TEXT));}
        if(has(source,"lag.profile"))send(source,text("  ",MUTED).append(button("Profile 10 seconds","/lag profile 10","Measure entity and block-entity hotspots. Tick capacity is an estimate, not measured TPS; this is not a full JVM profile.")));
        else send(source,text("  Tick capacity is estimated from tick duration.",MUTED));
        return 1;
    }
    int profile(CommandSourceStack source,int seconds)throws CommandSyntaxException{
        if(!has(source,"lag")||!has(source,"lag.profile"))throw CommandSupport.error("Missing lag and lag.profile permissions.");if(requester!=null)throw CommandSupport.error("A diagnostic sample is already running.");
        timings.clear();calls.clear();requester=source;started=System.nanoTime();until=started+seconds*1_000_000_000L;ticks=0;gcBefore=gcCount();gcTimeBefore=gcTime();return reply(source,"Sampling entity and block-entity ticks for "+seconds+" seconds; results will appear here.");
    }
    private static long gcCount(){return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(b->Math.max(0,b.getCollectionCount())).sum();}
    private static long gcTime(){return ManagementFactory.getGarbageCollectorMXBeans().stream().mapToLong(b->Math.max(0,b.getCollectionTime())).sum();}
    public void registerEvents(IEventBus bus){bus.addListener((ServerTickEvent.Post e)->{
        if(requester==null)return;ticks++;if(System.nanoTime()<until)return;var source=requester;requester=null;
        if(!has(source,"lag")||!has(source,"lag.profile")){timings.clear();calls.clear();return;}
        if(source.getEntity() instanceof net.minecraft.server.level.ServerPlayer p&&e.getServer().getPlayerList().getPlayer(p.getUUID())!=p)return;
        double duration=(System.nanoTime()-started)/1e9;send(source,title("Performance","PROFILE COMPLETE"));
        send(source,row("Measured",String.format(Locale.ROOT,"%.1f TPS   •   %.1f seconds",ticks/duration,duration),TEXT));
        send(source,row("GC",String.format(Locale.ROOT,"%,d collections   •   %,d ms",gcCount()-gcBefore,gcTime()-gcTimeBefore),MUTED));
        var ranked=timings.entrySet().stream().sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(5).toList();
        for(int i=0;i<ranked.size();i++){var entry=ranked.get(i);String label=entry.getKey().split(" in ",2)[0].replace("entity ","").replace("block ","").replace("minecraft:","");
            if(label.length()>24)label=label.substring(0,24)+"…";
            send(source,row((i+1)+". "+label,String.format(Locale.ROOT,"%.1f ms   •   %.3f ms/call",entry.getValue()/1e6,entry.getValue()/1e6/calls.get(entry.getKey())),TEXT)
                .withStyle(s->s.withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,text(entry.getKey()+"\n"+calls.get(entry.getKey())+" measured calls",TEXT)))));}
        if(ranked.isEmpty())send(source,row("Hotspots","No entity or block-entity samples recorded.",MUTED));
        send(source,text("  Hover for location and call count.",MUTED));timings.clear();calls.clear();
    });bus.addListener((ServerStoppedEvent e)->{requester=null;timings.clear();calls.clear();});}
}
