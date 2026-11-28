package uk.co.crimecraft.crimeserveressentials.assets;

import com.google.gson.Gson;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Disk-only client transaction engine. All calls run on the serial asset worker, never the render thread. */
public final class AssetStore {
    private static final Gson JSON = new Gson();
    private static final int STATE_LIMIT = 24 * 1024 * 1024, JOURNAL_LIMIT = 40 * 1024 * 1024;
    private final Path root, metadata, stateFile, journalFile;
    private final IoHook hook;
    @FunctionalInterface interface IoHook { void beforeWrite(String path) throws IOException; }
    private record Managed(UUID owner, String hash) {}
    private record State(int schema, UUID revision, TreeMap<String, Managed> files) {}
    private record Change(String path, String oldHash, String newHash) {}
    private record Journal(UUID revision, List<Change> changes, String oldState) {}
    public static final class Plan {
        public final UUID server;
        public final AssetManifest manifest;
        public final List<Integer> needed;
        private final State prior;
        private final Path stage;
        private final Set<Integer> received = new HashSet<>();
        private int current = -1, offset;
        private Plan(UUID server, AssetManifest manifest, List<Integer> needed, State prior, Path stage) {
            this.server=server; this.manifest=manifest; this.needed=List.copyOf(needed); this.prior=prior; this.stage=stage;
        }
    }
    public AssetStore(Path gameDirectory) throws IOException { this(gameDirectory, path -> {}); }
    AssetStore(Path gameDirectory, IoHook hook) throws IOException {
        root=gameDirectory.toRealPath(); metadata=AssetPaths.directory(root,"config/crime/asset-sync");
        stateFile=metadata.resolve("managed.json"); journalFile=metadata.resolve("journal.json"); this.hook=hook;
    }
    private State empty() { return new State(1,new UUID(0,0),new TreeMap<>()); }
    private State readState() throws IOException {
        if (!Files.exists(stateFile,LinkOption.NOFOLLOW_LINKS)) return empty();
        try {
            var state=JSON.fromJson(new String(AssetPaths.read(root,stateFile,STATE_LIMIT),StandardCharsets.UTF_8),State.class);
            if(state==null || state.schema()!=1 || state.revision()==null || state.files()==null || state.files().size()>32768) throw new IllegalArgumentException("Invalid state");
            state.files().forEach((path,managed)->{
                AssetManifest.validatePath(path);
                if(managed==null || managed.owner()==null || managed.hash()==null || !managed.hash().matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Invalid managed asset");
            }); return state;
        } catch(RuntimeException failure){throw new IOException("Cannot read asset sync ownership state; original retained",failure);}
    }
    /** Roll back an interrupted apply, or recognize the atomic managed-state commit point. */
    public boolean recover() throws IOException {
        clearAbandonedStages();
        if(!Files.exists(journalFile,LinkOption.NOFOLLOW_LINKS))return false;
        try {
            var journal=JSON.fromJson(new String(AssetPaths.read(root,journalFile,JOURNAL_LIMIT),StandardCharsets.UTF_8),Journal.class);
            if(journal==null || journal.revision()==null || journal.changes()==null || journal.changes().size()>AssetManifest.MAX_FILES*2 || journal.oldState()==null)
                throw new IOException("Invalid asset recovery journal");
            if(readState().revision().equals(journal.revision())){Files.delete(journalFile);return false;}
            for(var change:journal.changes()) {
                var target=AssetPaths.asset(root,change.path()); var current=AssetPaths.hashIfPresent(root,target);
                if(Objects.equals(current,change.oldHash()))continue;
                if(!Objects.equals(current,change.newHash()))throw new IOException("Asset changed during interrupted update; recovery retained: "+change.path());
                hook.beforeWrite(change.path());
                if(change.oldHash()==null)Files.deleteIfExists(target);
                else {
                    var backup=metadata.resolve("history/"+journal.revision()+"/before/"+change.path());
                    byte[] bytes=AssetPaths.read(root,backup,AssetManifest.MAX_FILE);
                    if(!AssetManifest.hash(bytes).equals(change.oldHash()))throw new IOException("Asset backup failed verification");
                    AssetPaths.atomicWrite(root,target,bytes);
                }
            }
            AssetPaths.atomicWrite(root,stateFile,journal.oldState().getBytes(StandardCharsets.UTF_8));
            Files.delete(journalFile);return !journal.changes().isEmpty();
        } catch(RuntimeException failure){throw new IOException("Cannot recover interrupted asset sync",failure);}
    }
    private void clearAbandonedStages()throws IOException {
        var staging=metadata.resolve("staging");AssetPaths.check(root,staging);
        if(!Files.isDirectory(staging,LinkOption.NOFOLLOW_LINKS))return;
        try(var paths=Files.list(staging)){
            for(var directory:paths.limit(32).toList()){
                AssetPaths.check(root,directory);
                try{if(!UUID.fromString(directory.getFileName().toString()).toString().equals(directory.getFileName().toString()))continue;}
                catch(IllegalArgumentException notOurs){continue;}
                if(!Files.isDirectory(directory,LinkOption.NOFOLLOW_LINKS))continue;
                List<Path> files;
                try(var stream=Files.list(directory)){files=stream.limit(AssetManifest.MAX_FILES+1L).toList();}
                if(files.size()>AssetManifest.MAX_FILES || files.stream().anyMatch(p->!p.getFileName().toString().matches("[0-9]{1,4}")))continue;
                for(var file:files){AssetPaths.check(root,file);if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))throw new IOException("Unexpected staging entry");}
                for(var file:files)Files.delete(file);
                Files.delete(directory);
            }
        }
    }
    public Plan prepare(UUID server, AssetManifest manifest) throws IOException {
        var state=readState(); var needed=new ArrayList<Integer>();
        for(int i=0;i<manifest.entries().size();i++) {
            var entry=manifest.entries().get(i);
            if(!entry.hash().equals(AssetPaths.hashIfPresent(root,AssetPaths.asset(root,entry.path()))))needed.add(i);
        }
        var stage=metadata.resolve("staging/"+UUID.randomUUID()); AssetPaths.mkdir(root,stage);
        return new Plan(server,manifest,needed,state,stage);
    }
    /** Returns true once this requested file is complete and its size/hash are verified. */
    public boolean receive(Plan plan,int index,int offset,byte[] bytes) throws IOException {
        if(bytes.length>AssetManifest.CHUNK || !plan.needed.contains(index) || plan.received.contains(index))throw new IOException("Unexpected asset data");
        var entry=plan.manifest.entries().get(index);
        if(plan.current==-1){if(offset!=0)throw new IOException("Asset data starts at wrong offset");plan.current=index;plan.offset=0;}
        if(plan.current!=index || offset!=plan.offset || (long)offset+bytes.length>entry.size() || bytes.length==0 && entry.size()!=0)
            throw new IOException("Out-of-order or oversized asset data");
        var file=plan.stage.resolve(Integer.toString(index)); AssetPaths.check(root,file);
        if(offset==0)Files.write(file,bytes,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
        else Files.write(file,bytes,StandardOpenOption.APPEND);
        plan.offset+=bytes.length;
        if(plan.offset<entry.size())return false;
        if(!AssetManifest.hash(AssetPaths.read(root,file,AssetManifest.MAX_FILE)).equals(entry.hash()))throw new IOException("Downloaded asset failed verification: "+entry.path());
        plan.received.add(index);plan.current=-1;plan.offset=0;return true;
    }
    /** Per-file atomic replacement with a durable undo journal; manifest/state commits last. */
    public boolean apply(Plan plan,BooleanSupplier connected) throws IOException {
        if(plan.received.size()!=plan.needed.size())throw new IOException("Asset download is incomplete");
        var next=new TreeMap<>(plan.prior.files()); var desired=new HashSet<String>(); var changes=new ArrayList<Change>();
        for(int i=0;i<plan.manifest.entries().size();i++) {
            var entry=plan.manifest.entries().get(i);desired.add(entry.path());
            String old=AssetPaths.hashIfPresent(root,AssetPaths.asset(root,entry.path()));
            if(!entry.hash().equals(old)) {
                if(!plan.received.contains(i))throw new IOException("Local asset changed during sync: "+entry.path());
                changes.add(new Change(entry.path(),old,entry.hash()));
            }
            next.put(entry.path(),new Managed(plan.server,entry.hash()));
        }
        for(var item:plan.prior.files().entrySet())if(item.getValue().owner().equals(plan.server) && !desired.contains(item.getKey())) {
            String old=AssetPaths.hashIfPresent(root,AssetPaths.asset(root,item.getKey()));
            // Preserve locally edited files and files owned by another server.
            if(item.getValue().hash().equals(old))changes.add(new Change(item.getKey(),old,null));
            next.remove(item.getKey());
        }
        if(next.size()>32768)throw new IOException("Too many managed asset paths");
        if(changes.isEmpty() && next.equals(plan.prior.files()))return false;
        if(!connected.getAsBoolean())throw new IOException("Connection closed before asset apply");
        var revision=UUID.randomUUID(); var state=new State(1,revision,next);
        var journal=new Journal(revision,List.copyOf(changes),JSON.toJson(plan.prior));
        byte[] stateBytes=JSON.toJson(state).getBytes(StandardCharsets.UTF_8),journalBytes=JSON.toJson(journal).getBytes(StandardCharsets.UTF_8);
        if(stateBytes.length>STATE_LIMIT || journalBytes.length>JOURNAL_LIMIT)throw new IOException("Asset ownership/recovery metadata limit exceeded");
        for(var change:changes)if(change.oldHash()!=null) {
            var original=AssetPaths.asset(root,change.path());
            var backup=metadata.resolve("history/"+revision+"/before/"+change.path());
            byte[] before=AssetPaths.read(root,original,AssetManifest.MAX_FILE);
            if(!AssetManifest.hash(before).equals(change.oldHash()))throw new IOException("Local asset changed while preparing backup: "+change.path());
            AssetPaths.atomicWrite(root,backup,before);
        }
        AssetPaths.atomicWrite(root,journalFile,journalBytes);
        try {
            for(var change:changes) {
                if(!connected.getAsBoolean())throw new IOException("Connection closed during asset apply");
                hook.beforeWrite(change.path());var target=AssetPaths.asset(root,change.path());
                if(change.newHash()==null)Files.deleteIfExists(target);
                else {
                    int index=-1;for(int i:plan.needed)if(plan.manifest.entries().get(i).path().equals(change.path())){index=i;break;}
                    byte[] bytes=AssetPaths.read(root,plan.stage.resolve(Integer.toString(index)),AssetManifest.MAX_FILE);
                    if(!AssetManifest.hash(bytes).equals(change.newHash()))throw new IOException("Staged asset changed before apply");
                    AssetPaths.atomicWrite(root,target,bytes);
                }
            }
            if(!connected.getAsBoolean())throw new IOException("Connection closed before asset commit");
            AssetPaths.atomicWrite(root,stateFile,stateBytes);
            Files.delete(journalFile);return !changes.isEmpty();
        } catch(IOException | RuntimeException failure) {
            try{recover();}catch(Exception recovery){failure.addSuppressed(recovery);}
            throw failure;
        }
    }
    public void discard(Plan plan) throws IOException {
        // Only generated flat staging files are removed, with checked absolute paths.
        AssetPaths.check(root,plan.stage);
        if(!Files.exists(plan.stage,LinkOption.NOFOLLOW_LINKS))return;
        try(var files=Files.list(plan.stage)){for(var file:files.toList()){AssetPaths.check(root,file);Files.delete(file);}}
        Files.deleteIfExists(plan.stage);
    }
}
