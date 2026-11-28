package uk.co.crimecraft.crimeserveressentials.assets;

import io.netty.buffer.Unpooled;
import java.nio.file.*;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AssetProtocolTest {
    @TempDir Path game;
    @Test void rejectsTraversalAbsolutePathsCaseAliasesAndWindowsDeviceNames(){
        for(String path:List.of("../startup_scripts/a.js","quests/../a.txt","/quests/a.txt","C:/a.txt","quests\\a.txt","QUESTS/a.txt","quests/con.txt","quests/nul/a.txt","quests/a./b.txt","quests//a.txt"))
            assertThrows(IllegalArgumentException.class,()->AssetManifest.validatePath(path),path);
    }
    @Test void scansServerBytesAndRejectsInconsistentManifests()throws Exception{
        Files.createDirectories(game.resolve("kubejs/assets/quests"));Files.writeString(game.resolve("kubejs/assets/quests/b.txt"),"B");Files.writeString(game.resolve("kubejs/assets/quests/a.txt"),"A");
        var snapshot=AssetManifest.scan(game);assertEquals(List.of("quests/a.txt","quests/b.txt"),snapshot.manifest().entries().stream().map(AssetManifest.Entry::path).toList());assertEquals(2,snapshot.manifest().totalBytes());
        assertThrows(IllegalArgumentException.class,()->new AssetManifest(snapshot.manifest().entries(),"0".repeat(64),2));
        var e=snapshot.manifest().entries().getFirst();assertThrows(IllegalArgumentException.class,()->AssetManifest.of(List.of(e,e)));
        var parent=new AssetManifest.Entry("quests",1,AssetManifest.hash(new byte[]{1}));
        assertThrows(IllegalArgumentException.class,()->AssetManifest.of(List.of(parent,e)));
    }
    @Test void rootAssetsSuchAsExistingZipBundlesAreAlsoSynchronized()throws Exception{
        Files.createDirectories(game.resolve("kubejs/assets"));Files.writeString(game.resolve("kubejs/assets/bundle.zip"),"fixture");
        assertEquals("bundle.zip",AssetManifest.scan(game).manifest().entries().getFirst().path());
    }
    @Test void allConfigurationPacketsRoundTripWithBoundedCodecs(){
        UUID id=UUID.randomUUID();String hash=AssetManifest.hash("bytes".getBytes());var entry=new AssetManifest.Entry("quests/a.txt",5,hash);
        roundTrip(AssetSyncPackets.Header.CODEC,new AssetSyncPackets.Header(id,UUID.randomUUID(),1,5,hash));
        roundTrip(AssetSyncPackets.Page.CODEC,new AssetSyncPackets.Page(id,0,List.of(entry)));
        roundTrip(AssetSyncPackets.End.CODEC,new AssetSyncPackets.End(id));roundTrip(AssetSyncPackets.Need.CODEC,new AssetSyncPackets.Need(id,0,0));
        roundTrip(AssetSyncPackets.Applied.CODEC,new AssetSyncPackets.Applied(id,hash,true));
        var b=new FriendlyByteBuf(Unpooled.buffer());try{var data=new AssetSyncPackets.Data(id,0,0,"bytes".getBytes());AssetSyncPackets.Data.CODEC.encode(b,data);var decoded=AssetSyncPackets.Data.CODEC.decode(b);assertEquals(data.session(),decoded.session());assertArrayEquals(data.bytes(),decoded.bytes());assertEquals(0,b.readableBytes());}finally{b.release();}
    }
    private static <T> void roundTrip(StreamCodec<FriendlyByteBuf,T> codec,T value){var b=new FriendlyByteBuf(Unpooled.buffer());try{codec.encode(b,value);assertEquals(value,codec.decode(b));assertEquals(0,b.readableBytes());}finally{b.release();}}
    @Test void decodersRejectOversizedPagesAndChunksBeforeAllocatingThem(){
        var b=new FriendlyByteBuf(Unpooled.buffer());try{b.writeUUID(UUID.randomUUID());b.writeVarInt(0);b.writeVarInt(AssetManifest.PAGE+1);var input=b;assertThrows(IllegalArgumentException.class,()->AssetSyncPackets.Page.CODEC.decode(input));}finally{b.release();}
        b=new FriendlyByteBuf(Unpooled.buffer());try{b.writeUUID(UUID.randomUUID());b.writeVarInt(0);b.writeVarInt(0);b.writeVarInt(AssetManifest.CHUNK+1);var input=b;assertThrows(RuntimeException.class,()->AssetSyncPackets.Data.CODEC.decode(input));}finally{b.release();}
    }
    @Test void serverAllowsOnlySequentialChunksAndNeverReadsAnArbitraryPath()throws Exception{
        var bytes=new byte[AssetManifest.CHUNK+3];Arrays.fill(bytes,(byte)7);var entry=new AssetManifest.Entry("quests/a.bin",bytes.length,AssetManifest.hash(bytes));
        var session=new AssetSyncServer.Session();session.snapshot=new AssetManifest.Snapshot(AssetManifest.of(List.of(entry)),List.of(bytes));
        assertThrows(java.io.IOException.class,()->AssetSyncServer.chunk(session,new AssetSyncPackets.Need(session.id,1,0)));
        var first=AssetSyncServer.chunk(session,new AssetSyncPackets.Need(session.id,0,0));assertEquals(AssetManifest.CHUNK,first.bytes().length);
        assertThrows(java.io.IOException.class,()->AssetSyncServer.chunk(session,new AssetSyncPackets.Need(session.id,0,0)));
        var last=AssetSyncServer.chunk(session,new AssetSyncPackets.Need(session.id,0,AssetManifest.CHUNK));assertEquals(3,last.bytes().length);
        assertThrows(java.io.IOException.class,()->AssetSyncServer.chunk(session,new AssetSyncPackets.Need(session.id,0,AssetManifest.CHUNK)));
    }
}
