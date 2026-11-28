package uk.co.crimecraft.crimeserveressentials.presentation;

import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import uk.co.crimecraft.crimeserveressentials.CrimeServerEssentials;

/** Viewer-specific, server-authoritative snapshot; never includes hidden player UUIDs. */
public record TabPriorityPayload(List<Entry> entries) implements CustomPacketPayload {
    public static final int MAX_ENTRIES=4096;
    public record Entry(UUID player,int priority) {}
    public TabPriorityPayload {entries=List.copyOf(entries);if(entries.size()>MAX_ENTRIES)throw new IllegalArgumentException("Too many tab priorities");}
    public static final Type<TabPriorityPayload> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(CrimeServerEssentials.MOD_ID,"tab_priority"));
    public static final StreamCodec<RegistryFriendlyByteBuf,TabPriorityPayload> CODEC=StreamCodec.of(
        (buffer,value)->{buffer.writeVarInt(value.entries().size());for(var entry:value.entries()){buffer.writeUUID(entry.player());buffer.writeInt(entry.priority());}},
        buffer->{int size=buffer.readVarInt();if(size<0||size>MAX_ENTRIES)throw new IllegalArgumentException("Invalid tab priority count");var entries=new ArrayList<Entry>(size);for(int i=0;i<size;i++)entries.add(new Entry(buffer.readUUID(),buffer.readInt()));return new TabPriorityPayload(entries);});
    @Override public Type<TabPriorityPayload> type(){return TYPE;}
    public static void register(IEventBus bus,IPayloadHandler<TabPriorityPayload> handler){bus.addListener((RegisterPayloadHandlersEvent event)->event.registrar("1").optional().playToClient(TYPE,CODEC,handler));}
}
