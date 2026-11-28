package uk.co.crimecraft.crimeserveressentials.module.audit;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import java.util.*;

public final class AuditService {
    private static volatile AuditService active;
    private record Location(ServerLevel level, BlockPos pos) {}
    private record Pending(BlockSnapshot before, AuditContext.Actor actor) {}
    private final MinecraftServer server;
    private final Map<Location,Pending> blocks=new LinkedHashMap<>();
    private final List<AuditRecord> events=new ArrayList<>();
    private long eventBytes;
    private final Map<String, AuditStore.AdmissionFailure> rejectedTransactions = new LinkedHashMap<>();
    private boolean admissionClosed;
    private final Map<net.minecraft.world.level.block.entity.BlockEntity,BlockSnapshot> entityBaselines=new WeakHashMap<>();
    private final Map<net.minecraft.world.level.block.entity.BlockEntity,AuditContext.Actor> dirtyEntities=new LinkedHashMap<>();
    private final AuditStore store;
    private long captureFailures;
    private boolean applying;

    public AuditService(MinecraftServer server) {
        this.server=server;
        store=new AuditStore(server.getWorldPath(LevelResource.ROOT).resolve("crimeserveressentials/audit.sqlite"),EssentialsConfig.AUDIT_QUEUE.get(), EssentialsConfig.AUDIT_BUFFER_MIB.get() * 1048576L);
        active=this;
    }
    public static AuditService active() { return active; }
    public static boolean tracking(Level level) {
        var a=active;
        return a!=null && !a.applying && level instanceof ServerLevel && level.getServer()==a.server
                && a.server.isSameThread() && EssentialsConfig.AUDIT_ENABLED.get();
    }
    /** Called before an actual Level.setBlock attempt; finalized at tick end to exclude reverted placements. */
    public static void changing(Level level,BlockPos pos,net.minecraft.world.level.block.state.BlockState next) {
        if(!tracking(level) || !level.hasChunkAt(pos)) return;
        var actor=AuditContext.current();
        if(actor==null && (!EssentialsConfig.AUDIT_NATURAL.get() || level.getBlockState(pos).getBlock()==next.getBlock())) return;
        var a=active; var location=new Location((ServerLevel)level,pos.immutable());
        if(a.blocks.containsKey(location)) {
            var prior=a.blocks.get(location);
            if(!Objects.equals(prior.actor(),actor)) a.blocks.put(location,new Pending(prior.before(),null));
            return;
        }
        if(a.blocks.size()>=EssentialsConfig.AUDIT_QUEUE.get()) { a.captureFailure(new IllegalStateException("Per-tick block snapshot capacity exceeded")); return; }
        try { a.blocks.put(location,new Pending(BlockSnapshot.capture(level,pos),actor)); }
        catch(Exception failure) { a.captureFailure(failure); }
    }
    public void record(ServerPlayer player,String action,BlockPos pos,String target,String details,String before,String after) {
        var context=AuditContext.current();
        record(player.serverLevel(),pos,player.getUUID().toString(),player.getGameProfile().getName(),action,target,details,before,after,
                context==null?UUID.randomUUID().toString():context.transaction());
    }
    public void record(ServerLevel level,BlockPos pos,String actor,String name,String action,String target,String details,String before,String after,String transaction) {
        if(!tracking(level)) return;
        stage(new AuditRecord(0,System.currentTimeMillis(),actor,name,action,level.dimension().location().toString(),pos.getX(),pos.getY(),pos.getZ(),target,details,before,after,transaction));
    }
    public static String item(ItemStack stack,ServerLevel level) { return stack.isEmpty()?"":stack.save(level.registryAccess()).toString(); }
    public static void baseline(net.minecraft.world.level.block.entity.BlockEntity entity) {
        if(!tracking(entity.getLevel())) return;
        try { active.entityBaselines.put(entity,new BlockSnapshot(net.minecraft.nbt.NbtUtils.writeBlockState(entity.getBlockState()).toString(),entity.saveWithFullMetadata(entity.getLevel().registryAccess()).toString())); }
        catch(Exception failure) { active.captureFailure(failure); }
    }
    public void unlocated(String action,String target,String details,String before,String after) {
        if(!server.isSameThread() || !EssentialsConfig.AUDIT_ENABLED.get()) return;
        var actor=AuditContext.current();
        stage(new AuditRecord(0,System.currentTimeMillis(),actor==null?"":actor.uuid(),actor==null?"#environment":actor.name(),action,"#unlocated",0,0,0,target,details,before,after,
                actor==null?UUID.randomUUID().toString():actor.transaction()));
    }
    private void stage(AuditRecord record) {
        if (admissionClosed) return;
        String tx = record.transaction();
        var prior = tx.isEmpty() ? null : rejectedTransactions.get(tx);
        if (prior != null) { rejectedTransactions.put(tx, new AuditStore.AdmissionFailure(tx, prior.records() + 1, prior.reason())); return; }
        String reason = events.size() >= EssentialsConfig.AUDIT_QUEUE.get() ? "Per-tick event capacity exceeded" : null;
        if (reason == null && !store.retain(record)) reason = "Audit pending payload budget exceeded";
        if (reason != null) {
            int removed = 0; long released = 0;
            if (!tx.isEmpty()) for (var iterator = events.iterator(); iterator.hasNext();) {
                var accepted = iterator.next();
                if (accepted.transaction().equals(tx)) { iterator.remove(); released += AuditStore.estimate(accepted); removed++; }
            }
            store.release(released); eventBytes -= released;
            // Bound rejection bookkeeping too. On saturation, reject the remaining entire tick.
            if (rejectedTransactions.size() >= 1024) {
                store.release(eventBytes); events.clear(); eventBytes = 0; admissionClosed = true;
                rejectedTransactions.clear();
                rejectedTransactions.put("", new AuditStore.AdmissionFailure("", 0, "Admission metadata full; entire remaining tick rejected"));
            } else rejectedTransactions.put(tx.isEmpty() ? "#independent-" + UUID.randomUUID() : tx, new AuditStore.AdmissionFailure(tx, removed + 1, reason));
            captureFailure(new IllegalStateException(reason)); return;
        }
        events.add(record); eventBytes += AuditStore.estimate(record);
    }
    public static void dirty(net.minecraft.world.level.block.entity.BlockEntity entity) {
        if(!tracking(entity.getLevel())) return;
        var a=active;
        if(!a.entityBaselines.containsKey(entity)) { baseline(entity); return; }
        if(a.dirtyEntities.size()>=EssentialsConfig.AUDIT_QUEUE.get()) { a.captureFailure(new IllegalStateException("Dirty block-entity capacity exceeded")); return; }
        var actor=AuditContext.current();
        if(a.dirtyEntities.containsKey(entity) && !Objects.equals(a.dirtyEntities.get(entity),actor)) a.dirtyEntities.put(entity,null);
        else a.dirtyEntities.put(entity,actor);
    }
    public void tick() { flush(server.getTickCount()%EssentialsConfig.AUDIT_ENTITY_INTERVAL.get()==0); }
    public void flush() { flush(true); }
    private void flush(boolean includeEntities) {
        for(var entry:blocks.entrySet()) {
            var location=entry.getKey(); var pending=entry.getValue();
            try {
                if(!location.level().hasChunkAt(location.pos())) { captureFailure(new IllegalStateException("Chunk unloaded before audit snapshot")); continue; }
                var after=BlockSnapshot.capture(location.level(),location.pos());
                if(pending.before().equivalent(after)) continue;
                var actor=pending.actor();
                record(location.level(),location.pos(),actor==null?"":actor.uuid(),actor==null?"#environment":actor.name(),"block",
                        BuiltInRegistries.BLOCK.getKey(location.level().getBlockState(location.pos()).getBlock()).toString(),
                        actor==null?"environment/automation":actor.cause(),pending.before().encode(),after.encode(),actor==null?UUID.randomUUID().toString():actor.transaction());
            } catch(Exception failure) { captureFailure(failure); }
        }
        blocks.clear();
        if(includeEntities) {
        for(var entry:dirtyEntities.entrySet()) {
            var entity=entry.getKey(); var actor=entry.getValue();
            try {
                if(entity.isRemoved() || !(entity.getLevel() instanceof ServerLevel level) || !level.hasChunkAt(entity.getBlockPos())) continue;
                var before=entityBaselines.get(entity); var after=BlockSnapshot.capture(level,entity.getBlockPos());
                entityBaselines.put(entity,after);
                if(before!=null && !before.equivalent(after)) record(level,entity.getBlockPos(),actor==null?"":actor.uuid(),actor==null?"#environment":actor.name(),
                        "block_entity",BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()).toString(),actor==null?"automation/other-mod":actor.cause(),before.encode(),after.encode(),
                        actor==null?UUID.randomUUID().toString():actor.transaction());
            } catch(Exception failure) { captureFailure(failure); }
        }
        dirtyEntities.clear();
        }
        if(!events.isEmpty() || !rejectedTransactions.isEmpty()) {
            store.appendReserved(List.copyOf(events), eventBytes, List.copyOf(rejectedTransactions.values()));
            events.clear(); eventBytes = 0; rejectedTransactions.clear(); admissionClosed = false;
        }
    }
    public void captureFailure(Exception failure) {
        if(++captureFailures==1 || captureFailures%100==0) LogUtils.getLogger().error("CrimeAudit capture failure; coverage is incomplete",failure);
    }
    public String status() { return store.status()+", capture failures="+captureFailures+", CEconomy="+net.neoforged.fml.ModList.get().isLoaded("ceconomy"); }
    public boolean healthy() { return store.healthy() && captureFailures==0; }
    public long captureFailures() { return captureFailures; }
    public AuditStore store() { return store; }
    public MinecraftServer server() { return server; }
    public void applying(boolean value) { applying=value; }
    public void stop() { flush(); active=null; store.close(); blocks.clear(); events.clear(); entityBaselines.clear(); dirtyEntities.clear(); }
}
