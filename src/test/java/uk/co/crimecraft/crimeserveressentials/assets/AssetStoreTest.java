package uk.co.crimecraft.crimeserveressentials.assets;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AssetStoreTest {
    @TempDir Path game;
    private AssetStore store;
    private final UUID server=UUID.randomUUID();
    @BeforeEach void setup()throws Exception{store=new AssetStore(game);}
    private AssetManifest manifest(Map<String,String> files){return AssetManifest.of(files.entrySet().stream().map(e->{byte[] b=e.getValue().getBytes(java.nio.charset.StandardCharsets.UTF_8);return new AssetManifest.Entry(e.getKey(),b.length,AssetManifest.hash(b));}).toList());}
    private void send(AssetStore.Plan plan,Map<String,String> files)throws Exception {
        for(int index:plan.needed){byte[] b=files.get(plan.manifest.entries().get(index).path()).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            if(b.length==0)assertTrue(store.receive(plan,index,0,b));
            for(int offset=0;offset<b.length;offset+=AssetManifest.CHUNK){int end=Math.min(offset+AssetManifest.CHUNK,b.length);assertEquals(end==b.length,store.receive(plan,index,offset,Arrays.copyOfRange(b,offset,end)));}}
    }
    private boolean sync(Map<String,String> files)throws Exception{var plan=store.prepare(server,manifest(files));send(plan,files);boolean changed=store.apply(plan,()->true);store.discard(plan);return changed;}
    private Path asset(String path)throws Exception{return AssetPaths.asset(game.toRealPath(),path);}
    private void write(String path,String text)throws Exception{var p=asset(path);Files.createDirectories(p.getParent());Files.writeString(p,text);}
    @Test void firstDownloadThenIdenticalJoinTransfersNothingAndNeedsNoReload()throws Exception{
        var files=Map.of("quests/lang/en_us.json","{\"name\":\"district\"}","quests/textures/gui/panel.png","texture");
        assertTrue(sync(files));var plan=store.prepare(server,manifest(files));assertTrue(plan.needed.isEmpty());assertFalse(store.apply(plan,()->true));store.discard(plan);
        assertEquals("texture",Files.readString(asset("quests/textures/gui/panel.png")));
    }
    @Test void onlyChangedOrMissingFilesAreRequestedEvenWithSameTimestampAndSize()throws Exception{
        var first=Map.of("quests/a.txt","aaa","quests/b.txt","bbb");sync(first);var timestamp=Files.getLastModifiedTime(asset("quests/a.txt"));
        write("quests/a.txt","xxx");Files.setLastModifiedTime(asset("quests/a.txt"),timestamp);
        var plan=store.prepare(server,manifest(first));assertEquals(List.of(0),plan.needed);send(plan,first);assertTrue(store.apply(plan,()->true));store.discard(plan);
        Files.delete(asset("quests/b.txt"));plan=store.prepare(server,manifest(first));assertEquals(List.of(1),plan.needed);
    }
    @Test void unchangedExistingClientFilesAreAdoptedWithoutDownloadOrReload()throws Exception{
        write("quests/a.txt","same");var plan=store.prepare(server,manifest(Map.of("quests/a.txt","same")));
        assertTrue(plan.needed.isEmpty());assertFalse(store.apply(plan,()->true));store.discard(plan);
        assertTrue(sync(Map.of()));assertFalse(Files.exists(asset("quests/a.txt")));
    }
    @Test void removesOnlyPreviouslyManagedUneditedFilesPreservingUnrelatedAndEditedFiles()throws Exception{
        sync(Map.of("quests/delete.txt","delete","quests/edited.txt","original"));write("quests/edited.txt","local edit");write("local/keep.txt","mine");
        assertTrue(sync(Map.of()));assertFalse(Files.exists(asset("quests/delete.txt")));
        assertEquals("local edit",Files.readString(asset("quests/edited.txt")));assertEquals("mine",Files.readString(asset("local/keep.txt")));
        assertFalse(sync(Map.of()));
    }
    @Test void anotherServersFilesAreNotDeleted()throws Exception{
        sync(Map.of("quests/a.txt","A"));var other=UUID.randomUUID();var otherFiles=Map.of("other/b.txt","B");var plan=store.prepare(other,manifest(otherFiles));send(plan,otherFiles);assertTrue(store.apply(plan,()->true));store.discard(plan);
        assertTrue(sync(Map.of()));assertEquals("B",Files.readString(asset("other/b.txt")));
    }
    @Test void multiChunkAndZeroByteFilesAreVerified()throws Exception{
        var files=Map.of("quests/large.txt","x".repeat(AssetManifest.CHUNK*2+19),"quests/empty.txt","");assertTrue(sync(files));
        assertEquals(0,Files.size(asset("quests/empty.txt")));assertEquals(AssetManifest.CHUNK*2+19,Files.size(asset("quests/large.txt")));
    }
    @Test void invalidHashOffsetsAndReplayedChunksNeverTouchLiveAssets()throws Exception{
        write("quests/a.txt","old");var plan=store.prepare(server,manifest(Map.of("quests/a.txt","new")));
        assertThrows(IOException.class,()->store.receive(plan,0,1,new byte[]{1}));
        assertThrows(IOException.class,()->store.receive(plan,0,0,"bad".getBytes()));
        assertEquals("old",Files.readString(asset("quests/a.txt")));store.discard(plan);
        var valid=store.prepare(server,manifest(Map.of("quests/a.txt","new")));assertTrue(store.receive(valid,0,0,"new".getBytes()));
        assertThrows(IOException.class,()->store.receive(valid,0,0,"new".getBytes()));store.discard(valid);
    }
    @Test void interruptedDownloadAndCancelledApplyLeaveOriginalsIntact()throws Exception{
        sync(Map.of("quests/a.txt","old"));var files=Map.of("quests/a.txt","new","quests/b.txt","extra");var plan=store.prepare(server,manifest(files));
        assertThrows(IOException.class,()->store.apply(plan,()->true));send(plan,files);
        assertThrows(IOException.class,()->store.apply(plan,()->false));assertEquals("old",Files.readString(asset("quests/a.txt")));assertFalse(Files.exists(asset("quests/b.txt")));store.discard(plan);
    }
    @Test void partialApplyRollsBackAllFilesAndOwnershipState()throws Exception{
        sync(Map.of("quests/a.txt","old-a","quests/b.txt","old-b"));var calls=new AtomicInteger();store=new AssetStore(game,path->{if(calls.incrementAndGet()==2)throw new IOException("injected write failure");});
        var files=Map.of("quests/a.txt","new-a","quests/b.txt","new-b");var plan=store.prepare(server,manifest(files));send(plan,files);
        assertThrows(IOException.class,()->store.apply(plan,()->true));assertEquals("old-a",Files.readString(asset("quests/a.txt")));assertEquals("old-b",Files.readString(asset("quests/b.txt")));
        store=new AssetStore(game);assertTrue(store.prepare(server,manifest(files)).needed.size()==2);
    }
    @Test void recoveryAfterInterruptedRollbackRestoresPreviousGeneration()throws Exception{
        sync(Map.of("quests/a.txt","old-a","quests/b.txt","old-b"));var calls=new AtomicInteger();store=new AssetStore(game,path->{int n=calls.incrementAndGet();if(n==2 || n==3)throw new IOException("simulated interruption");});
        var files=Map.of("quests/a.txt","new-a","quests/b.txt","new-b");var plan=store.prepare(server,manifest(files));send(plan,files);assertThrows(IOException.class,()->store.apply(plan,()->true));
        assertEquals("new-a",Files.readString(asset("quests/a.txt")));store=new AssetStore(game);assertTrue(store.recover());
        assertEquals("old-a",Files.readString(asset("quests/a.txt")));assertEquals("old-b",Files.readString(asset("quests/b.txt")));assertFalse(store.recover());
    }
    @Test void replacedClientOriginalIsRetainedInHistory()throws Exception{
        write("quests/a.txt","client original");sync(Map.of("quests/a.txt","server"));
        try(var paths=Files.walk(game.resolve("config/crime/asset-sync/history"))){assertTrue(paths.filter(Files::isRegularFile).anyMatch(p->{try{return Files.readString(p).equals("client original");}catch(IOException e){throw new java.io.UncheckedIOException(e);}}));}
    }
    @Test void corruptedOwnershipStateDoesNotAuthorizeDeletion()throws Exception{
        sync(Map.of("quests/a.txt","keep"));Files.writeString(game.resolve("config/crime/asset-sync/managed.json"),"{");
        assertThrows(IOException.class,()->store.prepare(server,manifest(Map.of())));assertEquals("keep",Files.readString(asset("quests/a.txt")));
    }
    @Test void recoveryCleansOnlyGeneratedAbandonedStages()throws Exception{
        var files=Map.of("quests/a.txt","pending");var abandoned=store.prepare(server,manifest(files));send(abandoned,files);
        var keep=game.resolve("config/crime/asset-sync/staging/not-cse");Files.createDirectories(keep);Files.writeString(keep.resolve("notes.txt"),"keep");
        assertFalse(store.recover());assertTrue(Files.exists(keep.resolve("notes.txt")));assertFalse(Files.exists(asset("quests/a.txt")));
        store.discard(abandoned);
    }
    @Test void linkedAssetPathsAreRejected()throws Exception{
        Path outside=game.resolve("elsewhere");Files.createDirectories(outside);Files.createDirectories(game.resolve("kubejs/assets"));
        try{Files.createSymbolicLink(game.resolve("kubejs/assets/quests"),outside);}catch(IOException | UnsupportedOperationException noLinks){Assumptions.abort("Symbolic links unavailable");}
        assertThrows(IOException.class,()->store.prepare(server,manifest(Map.of("quests/a.txt","unsafe"))));assertFalse(Files.exists(outside.resolve("a.txt")));
    }
}
