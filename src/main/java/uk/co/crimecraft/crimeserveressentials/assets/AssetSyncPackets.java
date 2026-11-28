package uk.co.crimecraft.crimeserveressentials.assets;

import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.*;
import net.neoforged.neoforge.network.registration.HandlerThread;

/** Configuration-only protocol. File bytes never share the play-phase/gameplay handlers. */
public final class AssetSyncPackets {
    private AssetSyncPackets() {}
    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("crimeserveressentials","assets_"+name));
    }
    public record Header(UUID session,UUID server,int count,long total,String digest) implements CustomPacketPayload {
        public Header {
            if(count<0 || count>AssetManifest.MAX_FILES || total<0 || total>AssetManifest.MAX_TOTAL || !digest.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Invalid asset header");
        }
        public static final Type<Header> TYPE=AssetSyncPackets.type("header");
        public static final StreamCodec<FriendlyByteBuf,Header> CODEC=StreamCodec.of((b,p)->{b.writeUUID(p.session);b.writeUUID(p.server);b.writeVarInt(p.count);b.writeLong(p.total);b.writeUtf(p.digest,64);},
                b->new Header(b.readUUID(),b.readUUID(),b.readVarInt(),b.readLong(),b.readUtf(64)));
        @Override public Type<Header> type(){return TYPE;}
    }
    public record Page(UUID session,int start,List<AssetManifest.Entry> entries) implements CustomPacketPayload {
        public Page { entries=List.copyOf(entries);if(start<0 || start>AssetManifest.MAX_FILES || entries.isEmpty() || entries.size()>AssetManifest.PAGE)throw new IllegalArgumentException("Invalid asset page"); }
        public static final Type<Page> TYPE=AssetSyncPackets.type("page");
        public static final StreamCodec<FriendlyByteBuf,Page> CODEC=StreamCodec.of((b,p)->{
            b.writeUUID(p.session);b.writeVarInt(p.start);b.writeVarInt(p.entries.size());
            for(var entry:p.entries){b.writeUtf(entry.path(),AssetManifest.MAX_PATH);b.writeVarInt(entry.size());b.writeUtf(entry.hash(),64);}
        },b->{var id=b.readUUID();int start=b.readVarInt(),count=b.readVarInt();
            if(count<1 || count>AssetManifest.PAGE)throw new IllegalArgumentException("Oversized asset page");
            var entries=new ArrayList<AssetManifest.Entry>(count);
            for(int i=0;i<count;i++)entries.add(new AssetManifest.Entry(b.readUtf(AssetManifest.MAX_PATH),b.readVarInt(),b.readUtf(64)));
            return new Page(id,start,entries);
        });
        @Override public Type<Page> type(){return TYPE;}
    }
    public record End(UUID session) implements CustomPacketPayload {
        public static final Type<End> TYPE=AssetSyncPackets.type("end");
        public static final StreamCodec<FriendlyByteBuf,End> CODEC=StreamCodec.of((b,p)->b.writeUUID(p.session),b->new End(b.readUUID()));
        @Override public Type<End> type(){return TYPE;}
    }
    public record Data(UUID session,int index,int offset,byte[] bytes) implements CustomPacketPayload {
        public Data { if(index<0 || index>=AssetManifest.MAX_FILES || offset<0 || offset>AssetManifest.MAX_FILE || bytes.length>AssetManifest.CHUNK)throw new IllegalArgumentException("Invalid asset chunk"); }
        public static final Type<Data> TYPE=AssetSyncPackets.type("data");
        public static final StreamCodec<FriendlyByteBuf,Data> CODEC=StreamCodec.of((b,p)->{b.writeUUID(p.session);b.writeVarInt(p.index);b.writeVarInt(p.offset);b.writeByteArray(p.bytes);},
                b->new Data(b.readUUID(),b.readVarInt(),b.readVarInt(),b.readByteArray(AssetManifest.CHUNK)));
        @Override public Type<Data> type(){return TYPE;}
    }
    public record Need(UUID session,int index,int offset) implements CustomPacketPayload {
        public Need { if(index<0 || index>=AssetManifest.MAX_FILES || offset<0 || offset>AssetManifest.MAX_FILE)throw new IllegalArgumentException("Invalid asset request"); }
        public static final Type<Need> TYPE=AssetSyncPackets.type("need");
        public static final StreamCodec<FriendlyByteBuf,Need> CODEC=StreamCodec.of((b,p)->{b.writeUUID(p.session);b.writeVarInt(p.index);b.writeVarInt(p.offset);},
                b->new Need(b.readUUID(),b.readVarInt(),b.readVarInt()));
        @Override public Type<Need> type(){return TYPE;}
    }
    public record Applied(UUID session,String digest,boolean reloaded) implements CustomPacketPayload {
        public Applied {if(!digest.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Invalid asset acknowledgement");}
        public static final Type<Applied> TYPE=AssetSyncPackets.type("applied");
        public static final StreamCodec<FriendlyByteBuf,Applied> CODEC=StreamCodec.of((b,p)->{b.writeUUID(p.session);b.writeUtf(p.digest,64);b.writeBoolean(p.reloaded);},
                b->new Applied(b.readUUID(),b.readUtf(64),b.readBoolean()));
        @Override public Type<Applied> type(){return TYPE;}
    }
    @FunctionalInterface public interface ClientHandler { void receive(CustomPacketPayload payload,IPayloadContext context); }
    public static void register(IEventBus modBus,ClientHandler client) {
        modBus.addListener((RegisterPayloadHandlersEvent event)->{
            var registrar=event.registrar("asset-sync-1").optional();
            var receiving=registrar.executesOn(HandlerThread.NETWORK);
            receiving.configurationToClient(Header.TYPE,Header.CODEC,client::receive);
            receiving.configurationToClient(Page.TYPE,Page.CODEC,client::receive);
            receiving.configurationToClient(End.TYPE,End.CODEC,client::receive);
            receiving.configurationToClient(Data.TYPE,Data.CODEC,client::receive);
            registrar.configurationToServer(Need.TYPE,Need.CODEC,AssetSyncServer::need);
            registrar.configurationToServer(Applied.TYPE,Applied.CODEC,AssetSyncServer::applied);
        });
    }
}
