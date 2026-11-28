package uk.co.crimecraft.crimeserveressentials.assets;

import com.google.gson.Gson;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.configuration.ServerConfigurationPacketListener;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ConfigurationTask;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.network.configuration.ICustomConfigurationTask;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class AssetSyncServer {
    public static final ConfigurationTask.Type TASK=new ConfigurationTask.Type(net.minecraft.resources.ResourceLocation.parse("crimeserveressentials:asset_sync"));
    private static final int MAX_SESSIONS=8;
    private static final long TIMEOUT=300_000;
    private static volatile AssetSyncServer active;
    private record Settings(boolean enabled,UUID serverId) {}
    private final MinecraftServer server;
    private final Settings settings;
    private final Path game;
    private final Map<ServerConfigurationPacketListener,Session> sessions=new IdentityHashMap<>();
    private final ExecutorService worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(MAX_SESSIONS),r->{var t=new Thread(r,"CSE asset snapshot");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    private AssetManifest.Snapshot cached;
    static final class Session {
        final UUID id=UUID.randomUUID(); long touched=System.currentTimeMillis();
        AssetManifest.Snapshot snapshot; int index=-1,offset; boolean complete;long bytes;
    }
    private AssetSyncServer(MinecraftServer server) throws IOException {
        this.server=server;game=FMLPaths.GAMEDIR.get().toRealPath();
        var file=AssetPaths.directory(game,"config/crime/crimeserveressentials-asset-sync.json");
        if(!Files.exists(file))AssetPaths.atomicWrite(game,file,new Gson().toJson(new Settings(true,UUID.randomUUID())).getBytes(StandardCharsets.UTF_8));
        try{settings=new Gson().fromJson(new String(AssetPaths.read(game,file,65536),StandardCharsets.UTF_8),Settings.class);}
        catch(RuntimeException failure){throw new IOException("Invalid asset sync configuration",failure);}
        if(settings==null || settings.serverId()==null)throw new IOException("Asset sync serverId must be a persistent UUID");
    }
    public static void register(IEventBus modBus,IEventBus gameBus) {
        AssetSyncPackets.register(modBus,(payload,context)->context.disconnect(Component.literal("Unexpected asset sync direction")));
        gameBus.addListener((ServerAboutToStartEvent event)->{
            try{active=new AssetSyncServer(event.getServer());}catch(IOException failure){throw new UncheckedIOException(failure);}
        });
        gameBus.addListener((ServerStoppingEvent event)->{var current=active;active=null;if(current!=null){current.worker.shutdownNow();current.sessions.clear();}});
        gameBus.addListener((ServerTickEvent.Post event)->{var current=active;if(current!=null && event.getServer()==current.server)current.sweep();});
        modBus.addListener((RegisterConfigurationTasksEvent event)->{
            var current=active;
            if(current==null || !current.settings.enabled() || !ModList.get().isLoaded("kubejs"))return;
            if(!event.getListener().hasChannel(AssetSyncPackets.Header.TYPE)) {
                event.getListener().disconnect(Component.literal("This server synchronizes KubeJS assets. Update CrimeServerEssentials on your client to 0.7.15 or later."));return;
            }
            event.register(new ICustomConfigurationTask(){
                @Override public ConfigurationTask.Type type(){return TASK;}
                @Override public void run(java.util.function.Consumer<CustomPacketPayload> sender){current.begin(event.getListener());}
            });
        });
    }
    private void begin(ServerConfigurationPacketListener listener) {
        sweep();
        if(sessions.size()>=MAX_SESSIONS){listener.disconnect(Component.literal("Asset synchronization is busy. Please reconnect shortly."));return;}
        var session=new Session();sessions.put(listener,session);
        try {
            CompletableFuture.supplyAsync(()->{
                try {
                    var snapshot=AssetManifest.scan(game);
                    if(cached!=null && cached.manifest().digest().equals(snapshot.manifest().digest()))return cached;
                    return cached=snapshot;
                }catch(IOException failure){throw new CompletionException(failure);}
            },worker).whenComplete((snapshot,failure)->{
                if(active!=this)return;
                server.execute(()->{
                    if(sessions.get(listener)!=session || !listener.getConnection().isConnected())return;
                    if(failure!=null){sessions.remove(listener);com.mojang.logging.LogUtils.getLogger().error("Cannot build KubeJS asset snapshot",failure);listener.disconnect(Component.literal("Server asset snapshot failed. Please contact an administrator."));return;}
                    session.snapshot=snapshot;session.touched=System.currentTimeMillis();var manifest=snapshot.manifest();
                    listener.send(new AssetSyncPackets.Header(session.id,settings.serverId(),manifest.entries().size(),manifest.totalBytes(),manifest.digest()));
                    for(int offset=0;offset<manifest.entries().size();offset+=AssetManifest.PAGE)
                        listener.send(new AssetSyncPackets.Page(session.id,offset,manifest.entries().subList(offset,Math.min(offset+AssetManifest.PAGE,manifest.entries().size()))));
                    listener.send(new AssetSyncPackets.End(session.id));
                });
            });
        }catch(RejectedExecutionException busy){sessions.remove(listener);listener.disconnect(Component.literal("Asset synchronization is busy. Please reconnect shortly."));}
    }
    private Session session(IPayloadContext context,UUID id) throws IOException {
        var current=sessions.get(context.listener());
        if(current==null || !current.id.equals(id) || current.snapshot==null)throw new IOException("Unexpected asset sync session");
        current.touched=System.currentTimeMillis();return current;
    }
    public static void need(AssetSyncPackets.Need request,IPayloadContext context) {
        var owner=active;
        try {
            if(owner==null)throw new IOException("Asset sync is unavailable");
            var session=owner.session(context,request.session());
            var data=chunk(session,request);
            context.reply(data);
        }catch(IOException failure){context.disconnect(Component.literal("Invalid asset synchronization request."));}
    }
    static AssetSyncPackets.Data chunk(Session session,AssetSyncPackets.Need request) throws IOException {
        if(request.index()>=session.snapshot.contents().size())throw new IOException("Unknown asset index");
        if(request.index()!=session.index) {
            if(request.index()<=session.index || session.index>=0 && !session.complete || request.offset()!=0)throw new IOException("Out-of-order asset request");
            session.index=request.index();session.offset=0;session.complete=false;
        }
        if(session.complete || request.offset()!=session.offset)throw new IOException("Replayed asset request");
        byte[] bytes=session.snapshot.contents().get(session.index);
        int end=Math.min(bytes.length,session.offset+AssetManifest.CHUNK);
        var data=new AssetSyncPackets.Data(session.id,session.index,session.offset,Arrays.copyOfRange(bytes,session.offset,end));
        session.bytes+=end-session.offset;session.offset=end;session.complete=end==bytes.length;return data;
    }
    public static void applied(AssetSyncPackets.Applied payload,IPayloadContext context) {
        var owner=active;
        try {
            if(owner==null)throw new IOException("Asset sync is unavailable");var session=owner.session(context,payload.session());
            if(!session.snapshot.manifest().digest().equals(payload.digest()) || session.index>=0 && !session.complete)throw new IOException("Incomplete asset acknowledgement");
            owner.sessions.remove(context.listener());
            com.mojang.logging.LogUtils.getLogger().info("KubeJS asset sync complete: {} transferred bytes; client reloaded: {}",session.bytes,payload.reloaded());
            context.finishCurrentTask(TASK);
        }catch(IOException failure){context.disconnect(Component.literal("Asset synchronization did not complete."));}
    }
    private void sweep() {
        var iterator=sessions.entrySet().iterator();long now=System.currentTimeMillis();
        while(iterator.hasNext()){
            var item=iterator.next();
            if(!item.getKey().getConnection().isConnected()){iterator.remove();continue;}
            if(now-item.getValue().touched>TIMEOUT){iterator.remove();item.getKey().disconnect(Component.literal("Asset synchronization timed out. Please reconnect."));}
        }
    }
}
