package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.util.*;
import io.netty.buffer.Unpooled;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.payload.ModdedNetworkPayload;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.registration.PayloadRegistration;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.*;

/** Exercises the transformed registry method, including NeoForge's direction guards. */
class OwoNetworkCodecTest {
    private record Probe(String value) implements CustomPacketPayload {
        static final Type<Probe> TYPE=new Type<>(ResourceLocation.parse("crimeserveressentials:codec_regression_test"));
        public Type<Probe> type(){return TYPE;}
    }
    @Test void ordinaryCodecsAreUnchanged() throws Exception {
        var codec=StreamCodec.<FriendlyByteBuf,Probe>unit(new Probe("plain"));
        withRegistration(codec,Optional.empty(),()->{
            assertSame(codec,NetworkRegistry.getCodec(Probe.TYPE.id(),ConnectionProtocol.PLAY,PacketFlow.CLIENTBOUND));
            assertSame(codec,NetworkRegistry.getCodec(Probe.TYPE.id(),ConnectionProtocol.PLAY,PacketFlow.SERVERBOUND));
        });
    }
    @Test void unknownPayloadsAndRejectedSetupDirectionStayRejected() {
        assertNull(NetworkRegistry.getCodec(Probe.TYPE.id(),ConnectionProtocol.PLAY,PacketFlow.CLIENTBOUND));
        assertNull(NetworkRegistry.getCodec(ModdedNetworkPayload.ID,ConnectionProtocol.CONFIGURATION,PacketFlow.SERVERBOUND));
        assertNotNull(NetworkRegistry.getCodec(ModdedNetworkPayload.ID,ConnectionProtocol.CONFIGURATION,PacketFlow.CLIENTBOUND));
    }
    @Test void realOwoCodecUnwrapsAndRoundTripsBothDirections() throws Exception {
        var server=new Probe("server");var client=new Probe("client");
        var serverCodec=StreamCodec.<FriendlyByteBuf,Probe>unit(server);
        var clientCodec=StreamCodec.<FriendlyByteBuf,Probe>unit(client);
        withRegistration(sided(serverCodec,clientCodec),Optional.empty(),()->{
            roundTrip(PacketFlow.CLIENTBOUND,clientCodec,client);
            roundTrip(PacketFlow.SERVERBOUND,serverCodec,server);
        });
    }
    @Test void owoCodecDoesNotBypassRegistrationDirectionChecks() throws Exception {
        var codec=StreamCodec.<FriendlyByteBuf,Probe>unit(new Probe("guarded"));
        withRegistration(sided(codec,codec),Optional.of(PacketFlow.SERVERBOUND),()->{
            assertNull(NetworkRegistry.getCodec(Probe.TYPE.id(),ConnectionProtocol.PLAY,PacketFlow.CLIENTBOUND));
            assertSame(codec,NetworkRegistry.getCodec(Probe.TYPE.id(),ConnectionProtocol.PLAY,PacketFlow.SERVERBOUND));
        });
    }
    @SuppressWarnings("unchecked")
    private StreamCodec<FriendlyByteBuf,Probe> sided(StreamCodec<FriendlyByteBuf,Probe> server,StreamCodec<FriendlyByteBuf,Probe> client)throws Exception {
        assumeTrue(net.neoforged.fml.ModList.get().isLoaded("owo"),"Provide -PnetworkIntegrationJar with the pinned oωo JAR");
        var type=Class.forName("io.wispforest.owo.network.neoforge.SidedPacketCodec");
        return (StreamCodec<FriendlyByteBuf,Probe>)type.getConstructor(StreamCodec.class,StreamCodec.class).newInstance(server,client);
    }
    @SuppressWarnings("unchecked")
    private void roundTrip(PacketFlow flow,StreamCodec<FriendlyByteBuf,Probe> expected,Probe value) {
        var actual=(StreamCodec<FriendlyByteBuf,Probe>)NetworkRegistry.getCodec(Probe.TYPE.id(),ConnectionProtocol.PLAY,flow);
        assertSame(expected,actual);
        var buffer=new FriendlyByteBuf(Unpooled.buffer());
        try{actual.encode(buffer,value);assertEquals(value,actual.decode(buffer));}finally{buffer.release();}
    }
    @SuppressWarnings("unchecked")
    private void withRegistration(StreamCodec<FriendlyByteBuf,Probe> codec,Optional<PacketFlow> flow,Runnable assertions)throws Exception {
        var field=NetworkRegistry.class.getDeclaredField("PAYLOAD_REGISTRATIONS");field.setAccessible(true);
        var registrations=(Map<ConnectionProtocol,Map<ResourceLocation,PayloadRegistration<?>>>)field.get(null);
        var play=registrations.get(ConnectionProtocol.PLAY);
        var previous=play.put(Probe.TYPE.id(),new PayloadRegistration<>(Probe.TYPE,codec,(payload,context)->{},List.of(ConnectionProtocol.PLAY),flow,"1",true));
        try{assertions.run();}finally{if(previous==null)play.remove(Probe.TYPE.id());else play.put(Probe.TYPE.id(),previous);}
    }
}
