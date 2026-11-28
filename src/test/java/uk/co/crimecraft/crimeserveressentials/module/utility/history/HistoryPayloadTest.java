package uk.co.crimecraft.crimeserveressentials.module.utility.history;

import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class HistoryPayloadTest {
    @BeforeAll static void bootstrap(){SharedConstants.tryDetectVersion();Bootstrap.bootStrap();}
    @Test void revisedNoteIdStatusAndFullTextRoundTrip(){
        var payload=new HistoryPayload(UUID.randomUUID(),true,true,"Target","","notes",0,1,
                List.of(new HistoryPayload.Entry("note-withdrawn","Reviewer","x".repeat(256),123,0,UUID.randomUUID().toString())),"");
        var buffer=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try { HistoryPayload.CODEC.encode(buffer,payload);assertEquals(payload,HistoryPayload.CODEC.decode(buffer)); }
        finally { buffer.release(); }
    }
    @Test void boundedNoteIdsAndHistoryActionsRoundTrip(){
        var action=new HistoryPayload.Action(UUID.randomUUID(),"notehistory",UUID.randomUUID().toString(),0);
        var buffer=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
        try {
            HistoryPayload.Action.CODEC.encode(buffer,action);assertEquals(action,HistoryPayload.Action.CODEC.decode(buffer));
            var invalid=new HistoryPayload(UUID.randomUUID(),false,true,"Target","","notes",0,1,List.of(new HistoryPayload.Entry("note","Staff","Text",0,0,"x".repeat(37))),"");
            assertThrows(RuntimeException.class,()->HistoryPayload.CODEC.encode(buffer,invalid));
        } finally { buffer.release(); }
    }
}
