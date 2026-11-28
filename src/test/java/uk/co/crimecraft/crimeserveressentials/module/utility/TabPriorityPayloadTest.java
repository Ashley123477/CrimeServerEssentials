package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.util.*;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.presentation.TabPriorityPayload;
import static org.junit.jupiter.api.Assertions.*;

class TabPriorityPayloadTest {
    @Test void snapshotPreservesIdentityAndFullSignedPriorityRange(){
        var payload=new TabPriorityPayload(List.of(new TabPriorityPayload.Entry(UUID.randomUUID(),Integer.MAX_VALUE),new TabPriorityPayload.Entry(UUID.randomUUID(),Integer.MIN_VALUE)));
        var buffer=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try{TabPriorityPayload.CODEC.encode(buffer,payload);assertEquals(payload,TabPriorityPayload.CODEC.decode(buffer));assertEquals(0,buffer.readableBytes());}finally{buffer.release();}
    }
    @Test void emptySnapshotClearsOrderingAndOversizedCountsAreRejectedBeforeAllocation(){
        var buffer=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try{TabPriorityPayload.CODEC.encode(buffer,new TabPriorityPayload(List.of()));assertTrue(TabPriorityPayload.CODEC.decode(buffer).entries().isEmpty());buffer.clear();buffer.writeVarInt(Integer.MAX_VALUE);assertThrows(IllegalArgumentException.class,()->TabPriorityPayload.CODEC.decode(buffer));buffer.clear();buffer.writeVarInt(-1);assertThrows(IllegalArgumentException.class,()->TabPriorityPayload.CODEC.decode(buffer));}finally{buffer.release();}
    }
}
