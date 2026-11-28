package uk.co.crimecraft.crimeserveressentials.module.utility.history;

import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import uk.co.crimecraft.crimeserveressentials.CrimeServerEssentials;

public record HistoryPayload(UUID token,boolean open,boolean allowed,String target,String query,String filter,int page,int total,List<Entry> entries,String feedback) implements CustomPacketPayload {
    public static final int PAGE_SIZE=5;
    public record Entry(String action,String staff,String reason,long time,long expiry,String noteId){
        public Entry(String action,String staff,String reason,long time,long expiry){this(action,staff,reason,time,expiry,"");}
    }
    public static final Type<HistoryPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(CrimeServerEssentials.MOD_ID,"punishment_history"));
    public static final StreamCodec<RegistryFriendlyByteBuf,HistoryPayload> CODEC=StreamCodec.of((b,p)->{
        b.writeUUID(p.token());b.writeBoolean(p.open());b.writeBoolean(p.allowed());b.writeUtf(p.target(),48);b.writeUtf(p.query(),64);b.writeUtf(p.filter(),16);b.writeVarInt(p.page());b.writeVarInt(p.total());
        if(p.entries().size()>PAGE_SIZE)throw new IllegalArgumentException("Too many history entries");b.writeVarInt(p.entries().size());
        for(var entry:p.entries()){b.writeUtf(entry.action(),32);b.writeUtf(entry.staff(),128);b.writeUtf(entry.reason(),256);b.writeLong(entry.time());b.writeLong(entry.expiry());b.writeUtf(entry.noteId(),36);}b.writeUtf(p.feedback(),256);
    },b->{
        UUID token=b.readUUID();boolean open=b.readBoolean(),allowed=b.readBoolean();String target=b.readUtf(48),query=b.readUtf(64),filter=b.readUtf(16);int page=b.readVarInt(),total=b.readVarInt(),count=b.readVarInt();
        if(page<0||total<0||total>1000||count<0||count>PAGE_SIZE)throw new IllegalArgumentException("Invalid history page");
        var entries=new ArrayList<Entry>();for(int i=0;i<count;i++)entries.add(new Entry(b.readUtf(32),b.readUtf(128),b.readUtf(256),b.readLong(),b.readLong(),b.readUtf(36)));
        return new HistoryPayload(token,open,allowed,target,query,filter,page,total,List.copyOf(entries),b.readUtf(256));
    });
    @Override public Type<HistoryPayload> type(){return TYPE;}
    public record Action(UUID token,String action,String value,int page) implements CustomPacketPayload {
        public static final Type<Action> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(CrimeServerEssentials.MOD_ID,"punishment_history_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Action> CODEC=StreamCodec.of((b,p)->{b.writeUUID(p.token());b.writeUtf(p.action(),16);b.writeUtf(p.value(),64);b.writeVarInt(p.page());},b->new Action(b.readUUID(),b.readUtf(16),b.readUtf(64),b.readVarInt()));
        @Override public Type<Action> type(){return TYPE;}
    }
    public static void register(IEventBus bus,IPayloadHandler<HistoryPayload> clientHandler){
        bus.addListener((RegisterPayloadHandlersEvent event)->{
            var registrar=event.registrar("3").optional();registrar.playToClient(TYPE,CODEC,clientHandler);
            registrar.playToServer(Action.TYPE,Action.CODEC,(payload,context)->{
                if(context.player() instanceof net.minecraft.server.level.ServerPlayer player&&HistoryService.active()!=null){var response=HistoryService.active().handle(player,payload);if(response!=null)context.reply(response);}
            });
        });
    }
}
