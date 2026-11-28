package uk.co.crimecraft.crimeserveressentials.client;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import uk.co.crimecraft.crimeserveressentials.assets.*;

/** Only this class knows about Minecraft's client. Filesystem work is serialized off the render/network threads. */
public final class AssetSyncClient {
    private final ExecutorService worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(16),r->{var t=new Thread(r,"CSE client assets");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    private final AtomicLong diskRevision=new AtomicLong(),loadedRevision=new AtomicLong();
    private volatile Session current;
    private static final class Session {
        final AssetSyncPackets.Header header;final IPayloadContext context;
        final List<AssetManifest.Entry> entries=new ArrayList<>();
        volatile boolean cancelled;boolean manifestDone,waiting;int fileCursor,offset;
        volatile long touched=System.currentTimeMillis();
        AssetStore store;AssetStore.Plan plan;
        Session(AssetSyncPackets.Header header,IPayloadContext context){this.header=header;this.context=context;}
    }
    public void register(IEventBus modBus,IEventBus gameBus) {
        AssetSyncPackets.register(modBus,this::receive);
        gameBus.addListener((ClientTickEvent.Post event)->{
            var session=current;
            if(session!=null && !session.context.connection().isConnected())cancel(session);
            else if(session!=null && System.currentTimeMillis()-session.touched>300_000)fail(session,session.context,new IOException("Asset synchronization timed out"));
        });
    }
    private boolean live(Session session){return current==session && !session.cancelled && session.context.connection().isConnected();}
    private synchronized void receive(CustomPacketPayload payload,IPayloadContext context) {
        try {
            if(payload instanceof AssetSyncPackets.Header header) {
                if(!ModList.get().isLoaded("kubejs"))throw new IOException("KubeJS must be installed to synchronize its assets");
                if(current!=null && current.context.connection()==context.connection())throw new IOException("Duplicate asset sync header");
                if(current!=null)cancel(current);
                current=new Session(header,context);return;
            }
            var session=current;
            if(session==null || session.context.connection()!=context.connection() || session.cancelled)throw new IOException("Unexpected asset sync payload");
            session.touched=System.currentTimeMillis();
            if(payload instanceof AssetSyncPackets.Page page) {
                require(session,page.session());
                if(session.manifestDone || page.start()!=session.entries.size() || session.entries.size()+page.entries().size()>session.header.count())throw new IOException("Invalid asset manifest page order");
                session.entries.addAll(page.entries());
            }else if(payload instanceof AssetSyncPackets.End end) {
                require(session,end.session());
                if(session.manifestDone || session.entries.size()!=session.header.count())throw new IOException("Incomplete asset manifest");
                session.manifestDone=true;
                var manifest=new AssetManifest(session.entries,session.header.digest(),session.header.total());
                submit(session,()->{
                    session.store=new AssetStore(FMLPaths.GAMEDIR.get());
                    if(session.store.recover())diskRevision.incrementAndGet();
                    if(!live(session))return;
                    session.plan=session.store.prepare(session.header.server(),manifest);
                    requestOrApply(session);
                });
            }else if(payload instanceof AssetSyncPackets.Data data) {
                require(session,data.session());
                if(!session.waiting || session.plan==null || session.fileCursor>=session.plan.needed.size()
                        || data.index()!=session.plan.needed.get(session.fileCursor) || data.offset()!=session.offset)throw new IOException("Unexpected asset data");
                session.waiting=false;
                submit(session,()->{
                    if(session.store.receive(session.plan,data.index(),data.offset(),data.bytes())){session.fileCursor++;session.offset=0;}
                    else session.offset+=data.bytes().length;
                    requestOrApply(session);
                });
            }else throw new IOException("Unknown asset sync packet");
        }catch(Exception failure){fail(current,context,failure);}
    }
    private void require(Session session,UUID id)throws IOException{if(!session.header.session().equals(id))throw new IOException("Asset session changed");}
    @FunctionalInterface private interface Work{void run()throws Exception;}
    private void submit(Session session,Work work){
        try{worker.execute(()->{
            try{if(live(session))work.run();}
            catch(Exception failure){fail(session,session.context,failure);}
        });}catch(RejectedExecutionException busy){fail(session,session.context,busy);}
    }
    private void requestOrApply(Session session)throws IOException {
        synchronized(this){
            if(!live(session))return;
            if(session.fileCursor<session.plan.needed.size()){
                session.waiting=true;
                session.context.reply(new AssetSyncPackets.Need(session.header.session(),session.plan.needed.get(session.fileCursor),session.offset));return;
            }
        }
        try{if(session.store.apply(session.plan,()->live(session)))diskRevision.incrementAndGet();}
        catch(IOException | RuntimeException failure){diskRevision.incrementAndGet();throw failure;}
        session.store.discard(session.plan);session.plan=null;
        if(!live(session))return;
        if(diskRevision.get()==loadedRevision.get()){acknowledge(session,false);return;}
        Minecraft.getInstance().execute(()->{
            if(!live(session))return;
            long revision=diskRevision.get();
            // This future is not acknowledged until the entire Minecraft resource reload succeeds.
            Minecraft.getInstance().reloadResourcePacks().whenComplete((ignored,failure)->{
                if(failure!=null){fail(session,session.context,failure);return;}
                loadedRevision.accumulateAndGet(revision,Math::max);acknowledge(session,true);
            });
        });
    }
    private synchronized void acknowledge(Session session,boolean reloaded){
        if(!live(session))return;
        session.context.reply(new AssetSyncPackets.Applied(session.header.session(),session.header.digest(),reloaded));
        com.mojang.logging.LogUtils.getLogger().info("KubeJS asset sync applied; automatic resource reload: {}",reloaded);
        current=null;
    }
    private synchronized void fail(Session session,IPayloadContext context,Throwable failure){
        com.mojang.logging.LogUtils.getLogger().error("KubeJS asset synchronization failed",failure);
        if(session!=null)cancel(session);
        context.disconnect(Component.literal("KubeJS asset sync failed: "+failure.getMessage()));
    }
    private synchronized void cancel(Session session){
        if(session.cancelled)return;session.cancelled=true;if(current==session)current=null;
        try{worker.execute(()->{if(session.plan!=null)try{session.store.discard(session.plan);}catch(IOException failure){com.mojang.logging.LogUtils.getLogger().warn("Retained interrupted asset staging data",failure);}});}
        catch(RejectedExecutionException ignored){/* Staging never touches live assets. */}
    }
}
