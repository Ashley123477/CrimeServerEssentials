package uk.co.crimecraft.crimeserveressentials.module.audit;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.exceptions.*;
import net.minecraft.commands.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.nbt.TagParser;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import static net.minecraft.commands.Commands.*;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.*;

public final class AuditCommands {
    private static final String LOOKUP="crimeserveressentials.audit.lookup", INSPECT="crimeserveressentials.audit.inspect",
            ROLLBACK="crimeserveressentials.audit.rollback", RESTORE="crimeserveressentials.audit.restore", PURGE="crimeserveressentials.audit.purge";
    private record Preview(String token,String owner,String permission,long expiry,List<RollbackPlan.Change> changes,boolean restore) {}
    private record Job(CommandSourceStack source,String permission,String transaction,boolean restore,Iterator<RollbackPlan.Change> changes,int[] counts) {}
    private final PermissionService permissions;
    private final AuditQuarantineCommands quarantine;
    private final Map<String,Preview> previews=new HashMap<>();
    private final Set<UUID> inspectors=new HashSet<>();
    private final Map<UUID,Long> inspectionCooldown=new HashMap<>();
    private final Map<String,String> busy=new HashMap<>();
    private final List<Job> jobs=new ArrayList<>();
    private final Map<String,UUID> recoveryRequests=new HashMap<>(), purgeRequests=new HashMap<>();
    private long generation;
    private record PurgeConfirmation(String token, long expiry, AuditStore.PurgePreview preview) {}
    private final Map<String,PurgeConfirmation> purgePreviews=new HashMap<>();
    private boolean purging;

    public AuditCommands(PermissionService permissions) { this.permissions=permissions; quarantine=new AuditQuarantineCommands(permissions); }
    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(literal("csaudit").requires(s->allowed(s,LOOKUP)||allowed(s,INSPECT)||allowed(s,ROLLBACK)||allowed(s,RESTORE)||allowed(s,PURGE)||quarantine.allowed(s))
                .executes(c->{
                    var source=c.getSource();send(source,title("Audit","STAFF TOOLS"));
                    if(allowed(source,INSPECT))send(source,text("  ",MUTED).append(button("Inspect","/csaudit inspect","Toggle click-to-inspect protection")));
                    if(allowed(source,LOOKUP))send(source,text("  ",MUTED).append(button("Recent history","/csaudit lookup","History in your current chunk")).append("  ").append(button("Storage health","/csaudit status","Audit recording health")));
                    if(allowed(source,ROLLBACK)||allowed(source,RESTORE))send(source,row("Recovery","/csaudit rollback block/chunk [minutes] [player]",TEXT));
                    if(allowed(source,RESTORE))send(source,row("Restore","/csaudit restore <batch>",TEXT));
                    if(allowed(source,PURGE))send(source,row("Purge","/csaudit purge <7d|1m|6m|1y> • preview then confirm",TEXT));
                    if(quarantine.allowed(source))send(source,row("Quarantine","/csaudit quarantine list • export <id> • acknowledge <id> <reason>",TEXT));
                    return 1;
                })
                .then(literal("status").requires(s->allowed(s,LOOKUP)).executes(c->{
                    var source=c.getSource();check(source,LOOKUP);var audit=service();var stats=audit.store().statistics();
                    send(source,title("Audit","PROTECTION LOG").append(text(audit.healthy()?"  HEALTHY":"  NEEDS ATTENTION",audit.healthy()?GREEN:RED)));
                    send(source,row("Storage",stats.ready()?"Connected":"Unavailable",stats.ready()?GREEN:RED));
                    send(source,row("Activity",stats.written()+" written this session  •  "+stats.queued()+" queued",TEXT));
                    send(source,row("Buffer",stats.bufferedBytes()/1024+" / "+stats.bufferLimit()/1024+" KiB • "+stats.quarantined()+" quarantined transactions",TEXT));
                    send(source,row("Retries",stats.pendingJournal()+" journal batches pending • "+stats.retries()+" retry attempts this session",TEXT));
                    send(source,row("Errors",stats.failures()+" storage  •  "+audit.captureFailures()+" capture",audit.healthy()?GREEN:RED));
                    send(source,row("Compression",audit.store().compressionStatus(),TEXT));
                    if(!stats.lastError().isEmpty())send(source,text("  Hover for the last storage error",RED).withStyle(s->s.withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,Component.literal(stats.lastError())))));
                    return 1;
                }))
                .then(literal("inspect").requires(s->allowed(s,INSPECT)).executes(c->{
                    check(c.getSource(),INSPECT); var p=c.getSource().getPlayerOrException();
                    boolean on=inspectors.add(p.getUUID()); if(!on) inspectors.remove(p.getUUID());
                    message(c.getSource(),"Audit inspector "+(on?"enabled. Click a block to inspect its history.":"disabled.")); return 1;
                }))
                .then(literal("lookup").requires(s->allowed(s,LOOKUP)).executes(c->lookup(c.getSource(),""))
                        .then(argument("filters",StringArgumentType.greedyString()).executes(c->lookup(c.getSource(),StringArgumentType.getString(c,"filters")))))
                .then(literal("show").requires(s->allowed(s,LOOKUP)).then(argument("id",LongArgumentType.longArg(1)).executes(c->{
                    var source=c.getSource(); check(source,LOOKUP);
                    async(source,LOOKUP,service().store().get(LongArgumentType.getLong(c,"id")),row->{
                        if(row==null) { message(source,"Record not found."); return; }
                        display(source,List.of(row)); snapshot(source,"Before",row.before());snapshot(source,"After",row.after());
                    }); return 1;
                })))
                .then(literal("rollback").requires(s->allowed(s,ROLLBACK))
                        .then(rollbackScope("block")).then(rollbackScope("chunk"))
                        .then(literal("at").then(argument("position",net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                .executes(c->rollbackAt(c.getSource(),net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(c,"position"),"block",60,null))
                                .then(argument("minutes",IntegerArgumentType.integer(1,5256000))
                                        .executes(c->rollbackAt(c.getSource(),net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(c,"position"),"block",IntegerArgumentType.getInteger(c,"minutes"),null))
                                        .then(argument("player",StringArgumentType.word()).executes(c->rollbackAt(c.getSource(),net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(c,"position"),"block",IntegerArgumentType.getInteger(c,"minutes"),StringArgumentType.getString(c,"player"))))))))
                .then(literal("restore").requires(s->allowed(s,RESTORE)).then(argument("batch",StringArgumentType.word()).executes(c->{
                    var source=c.getSource(); check(source,RESTORE); String batch=StringArgumentType.getString(c,"batch");
                    var a=service(); a.flush(); int limit=EssentialsConfig.AUDIT_ROLLBACK_LIMIT.get();
                    async(source,RESTORE,a.store().query(new AuditQuery(0,null,"rollback",null,null,null,null,null,null,batch,limit+1,0)),
                            rows->preview(source,RESTORE,rows,true)); return 1;
                }))
                        .then(restoreScope("block")).then(restoreScope("chunk"))
                        .then(literal("at").then(argument("batch",StringArgumentType.word()).then(argument("position",net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(c->{
                            var source=c.getSource(); check(source,RESTORE); var a=service(); a.flush();
                            var pos=net.minecraft.commands.arguments.coordinates.BlockPosArgument.getLoadedBlockPos(c,"position");
                            async(source,RESTORE,a.store().query(new AuditQuery(0,null,"rollback",source.getLevel().dimension().location().toString(),pos.getX(),pos.getY(),pos.getZ(),null,null,
                                    StringArgumentType.getString(c,"batch"),EssentialsConfig.AUDIT_ROLLBACK_LIMIT.get()+1,0)),rows->preview(source,RESTORE,rows,true)); return 1;
                        })))))
                .then(literal("recover").requires(s->allowed(s,RESTORE)).then(argument("batch",StringArgumentType.word()).executes(c->{
                    var source=c.getSource(); check(source,RESTORE); var a=service(); a.flush();
                    async(source,RESTORE,a.store().query(new AuditQuery(0,null,"rollback_intent",null,null,null,null,null,null,StringArgumentType.getString(c,"batch"),
                            EssentialsConfig.AUDIT_ROLLBACK_LIMIT.get()+1,0)),rows->preview(source,RESTORE,rows,true)); return 1;
                })))
                .then(literal("confirm").then(argument("token",StringArgumentType.word()).executes(c->confirm(c.getSource(),StringArgumentType.getString(c,"token")))))
                .then(purgeBranch())
                .then(quarantine.branch())
                .then(literal("cancel").executes(c->{
                    String actor=owner(c.getSource()); previews.remove(actor); purgePreviews.remove(actor); recoveryRequests.remove(actor); purgeRequests.remove(actor); busy.remove(actor); jobs.removeIf(job->owner(job.source()).equals(actor));
                    message(c.getSource(),"Preview and pending recovery cancelled. Already applied changes remain in their recovery batch."); return 1;
                })));
    }
    private com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> purgeBranch() {
        var branch=literal("purge").requires(s->allowed(s,PURGE));
        for(String age:List.of("7d","1m","6m","1y"))branch.then(literal(age).executes(c->purgePreview(c.getSource(),age)));
        branch.then(literal("confirm").then(argument("token",StringArgumentType.word()).executes(c->purgeConfirm(c.getSource(),StringArgumentType.getString(c,"token")))));
        branch.then(literal("cancel").executes(c->{check(c.getSource(),PURGE);String actor=owner(c.getSource());purgePreviews.remove(actor);purgeRequests.remove(actor);message(c.getSource(),"Purge preview cancelled. A purge already executing cannot be cancelled.");return 1;}));
        return branch;
    }
    private int purgePreview(CommandSourceStack source,String age) throws CommandSyntaxException {
        check(source,PURGE);
        if(purging)throw failure("An audit purge is already running.");
        var audit=service();audit.flush();
        long cutoff=AuditPurgeAge.cutoff(age,java.time.Instant.now());
        async(source,PURGE,audit.store().previewPurge(cutoff),preview->{
            if(preview.records()==0){message(source,"No eligible records older than "+age+". Protected rows in transactions crossing the cutoff: "+preview.protectedRecords());return;}
            String token=UUID.randomUUID().toString();
            purgePreviews.put(owner(source),new PurgeConfirmation(token,System.currentTimeMillis()+120000,preview));
            send(source,title("Audit","PURGE PREVIEW • "+preview.records()+" records"));
            send(source,row("Delete before",java.time.Instant.ofEpochMilli(cutoff).toString()+" ("+age+")",AMBER));
            send(source,row("Protected",preview.protectedRecords()+" older rows retained because their shared transaction/batch includes newer records",TEXT));
            send(source,text("This permanently deletes audit history across all players/dimensions, including eligible recovery batches. It does not change the world or inventory snapshots. No automatic retention is enabled.",RED));
            send(source,button("Confirm purge","/csaudit purge confirm "+token,"One-use token; expires in two minutes"));
        });return 1;
    }
    private int purgeConfirm(CommandSourceStack source,String token) throws CommandSyntaxException {
        check(source,PURGE);
        var preview=purgePreviews.get(owner(source));
        if(preview==null||!preview.token().equals(token)||preview.expiry()<System.currentTimeMillis())throw failure("Unknown or expired purge preview.");
        if(purging||!busy.isEmpty()||!jobs.isEmpty())throw failure("Wait for active audit recovery/purge operations to finish.");
        var audit=service();purging=true;clearPreviews();long issuedGeneration=generation;
        audit.flush();
        audit.store().purge(preview.preview(),owner(source),source.getTextName(),()->{
            // The worker asks the game thread immediately before deletion; no LuckPerms access off-thread.
            var authorized=new CompletableFuture<Boolean>();
            source.getServer().execute(()->authorized.complete(AuditService.active()==audit&&generation==issuedGeneration&&allowed(source,PURGE)&&connected(source)&&preview.expiry()>=System.currentTimeMillis()));
            try{return authorized.get(10,java.util.concurrent.TimeUnit.SECONDS);}catch(java.util.concurrent.TimeoutException stopped){return false;}
        }).whenComplete((result,error)->source.getServer().execute(()->{
            if(AuditService.active()!=audit)return;
            purging=false;
            if(!connected(source)||!allowed(source,PURGE))return;
            if(error!=null)source.sendFailure(Component.literal("Purge failed; inspect audit storage status and the server log."));
            else message(source,(result.applied()?"Removed "+result.removed()+" audit records. ":"")+result.message());
        }));return 1;
    }
    private com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> rollbackScope(String scope) {
        return literal(scope).executes(c->rollback(c.getSource(),scope,60,null))
                .then(argument("minutes",IntegerArgumentType.integer(1,5256000)).executes(c->rollback(c.getSource(),scope,IntegerArgumentType.getInteger(c,"minutes"),null))
                        .then(argument("player",StringArgumentType.word()).executes(c->rollback(c.getSource(),scope,IntegerArgumentType.getInteger(c,"minutes"),StringArgumentType.getString(c,"player")))));
    }
    private com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> restoreScope(String scope) {
        return literal(scope).then(argument("batch",StringArgumentType.word()).executes(c->{
            var source=c.getSource(); check(source,RESTORE); var a=service(); a.flush();
            var pos=scope.equals("block")?selectedBlock(source):source.getPlayerOrException().blockPosition();
            async(source,RESTORE,a.store().query(new AuditQuery(0,null,"rollback",source.getLevel().dimension().location().toString(),
                    scope.equals("block")?pos.getX():null,scope.equals("block")?pos.getY():null,scope.equals("block")?pos.getZ():null,
                    scope.equals("chunk")?pos.getX()>>4:null,scope.equals("chunk")?pos.getZ()>>4:null,StringArgumentType.getString(c,"batch"),
                    EssentialsConfig.AUDIT_ROLLBACK_LIMIT.get()+1,0)),rows->preview(source,RESTORE,rows,true)); return 1;
        }));
    }
    private boolean allowed(CommandSourceStack source,String node) { return EssentialsConfig.AUDIT_ENABLED.get() && permissions.has(source,node); }
    private void check(CommandSourceStack source,String node) throws CommandSyntaxException {
        if(!allowed(source,node)) throw failure("You do not have permission to do that.");
        if(purging&&(node.equals(ROLLBACK)||node.equals(RESTORE)))throw failure("Wait for the audit purge to finish before recovery.");
    }
    private static CommandSyntaxException failure(String text) { return new SimpleCommandExceptionType(Component.literal(text)).create(); }
    private static AuditService service() throws CommandSyntaxException {
        var a=AuditService.active(); if(a==null) throw failure("Audit module is not running. Restart after enabling it."); return a;
    }
    private static String owner(CommandSourceStack source) { return source.getEntity() instanceof ServerPlayer p?p.getUUID().toString():"#console"; }
    private static void message(CommandSourceStack source,String value) { send(source,notice("Audit",value)); }
    private static void snapshot(CommandSourceStack source,String label,String value) {
        send(source,text("  "+label+"  ",ACCENT).append(text(value.isEmpty()?"No snapshot":"Hover to inspect snapshot",MUTED)
                .withStyle(s->s.withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,Component.literal(shorten(value,4000)))))));
    }

    private int lookup(CommandSourceStack source,String filters) throws CommandSyntaxException {
        check(source,LOOKUP);
        var args=new HashMap<String,String>();
        for(String token:filters.isBlank()?new String[0]:filters.split("\\s+")) {
            String[] part=token.split(":",2);
            if(part.length!=2 || !Set.of("scope","time","user","action","page","dimension","tx").contains(part[0]) || args.put(part[0],part[1])!=null)
                throw failure("Invalid filter: "+token);
        }
        try {
            int minutes=Integer.parseInt(args.getOrDefault("time","60")); int page=Integer.parseInt(args.getOrDefault("page","1"));
            if(minutes<1 || minutes>5256000 || page<1 || page>100000) throw new IllegalArgumentException("Filter out of range");
            String scope=args.getOrDefault("scope","chunk"); if(!Set.of("block","chunk","all").contains(scope)) throw new IllegalArgumentException("Invalid scope");
            var p=source.getPosition(); var pos=BlockPos.containing(p); if(scope.equals("block")) pos=selectedBlock(source);
            String dimension=args.getOrDefault("dimension",scope.equals("all")?null:source.getLevel().dimension().location().toString());
            var q=new AuditQuery(Math.max(0,System.currentTimeMillis()-minutes*60000L),args.get("user"),args.get("action"),dimension,
                    scope.equals("block")?pos.getX():null,scope.equals("block")?pos.getY():null,scope.equals("block")?pos.getZ():null,
                    scope.equals("chunk")?pos.getX()>>4:null,scope.equals("chunk")?pos.getZ()>>4:null,args.get("tx"),6,(page-1)*5);
            var a=service(); a.flush();
            async(source,LOOKUP,a.store().query(q),rows->{
                display(source,rows.subList(0,Math.min(rows.size(),5)));
                var navigation=text("  Page "+page+"  ",MUTED);
                if(page>1)navigation.append(button("Previous",lookupPage(args,page-1),"Previous audit page")).append(" ");
                if(rows.size()>5)navigation.append(button("Next",lookupPage(args,page+1),"Next audit page"));
                send(source,navigation);
            });
        } catch(IllegalArgumentException failure) { throw failure("Invalid lookup filters: "+failure.getMessage()); }
        return 1;
    }
    private static BlockPos selectedBlock(CommandSourceStack source) throws CommandSyntaxException {
        var player=source.getPlayerOrException(); var hit=player.pick(8,0,false);
        if(!(hit instanceof net.minecraft.world.phys.BlockHitResult block) || hit.getType()!=net.minecraft.world.phys.HitResult.Type.BLOCK)
            throw failure("Look at a block within eight blocks.");
        return block.getBlockPos();
    }
    private int rollback(CommandSourceStack source,String scope,int minutes,String actor) throws CommandSyntaxException {
        check(source,ROLLBACK);
        var pos=scope.equals("block")?selectedBlock(source):source.getPlayerOrException().blockPosition();
        return rollbackAt(source,pos,scope,minutes,actor);
    }
    private int rollbackAt(CommandSourceStack source,BlockPos pos,String scope,int minutes,String actor) throws CommandSyntaxException {
        check(source,ROLLBACK); var a=service(); a.flush();
        int limit=EssentialsConfig.AUDIT_ROLLBACK_LIMIT.get();
        var q=new AuditQuery(Math.max(0,System.currentTimeMillis()-minutes*60000L),actor,"block",source.getLevel().dimension().location().toString(),
                scope.equals("block")?pos.getX():null,scope.equals("block")?pos.getY():null,scope.equals("block")?pos.getZ():null,
                scope.equals("chunk")?pos.getX()>>4:null,scope.equals("chunk")?pos.getZ()>>4:null,null,limit+1,0);
        async(source,ROLLBACK,a.store().query(q),rows->preview(source,ROLLBACK,rows,false)); return 1;
    }
    private void preview(CommandSourceStack source,String permission,List<AuditRecord> rows,boolean restore) {
        if(rows.size()>EssentialsConfig.AUDIT_ROLLBACK_LIMIT.get()) { message(source,"Too many records. Use a shorter time window or an individual block."); return; }
        var reduced=RollbackPlan.reduce(rows,restore); var changes=new ArrayList<RollbackPlan.Change>();
        int conflicts=reduced.discontinuous(), protectedBlocks=0;
        for(var change:reduced.changes()) {
            try {
                var level=source.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(change.dimension())));
                var pos=new BlockPos(change.x(),change.y(),change.z());
                var expected=BlockSnapshot.decode(change.expected()); var desired=BlockSnapshot.decode(change.desired());
                if(level==null || !level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                        || !expected.equivalent(BlockSnapshot.capture(level,pos))) { conflicts++; continue; }
                if(protectedBlock(expected,desired)) { protectedBlocks++; continue; }
                desired.resolve(level); if(!desired.equivalent(expected)) changes.add(change);
            } catch(Exception invalid) { conflicts++; }
        }
        if(changes.isEmpty()) { message(source,"No eligible blocks. Conflicts/unloaded="+conflicts+", protected block entities/economy="+protectedBlocks); return; }
        String token=UUID.randomUUID().toString();
        previews.put(owner(source),new Preview(token,owner(source),permission,System.currentTimeMillis()+120000,List.copyOf(changes),restore));
        message(source,(restore?"Restore":"Rollback")+" preview: "+changes.size()+" blocks; conflicts/unloaded="+conflicts+", protected="+protectedBlocks
                +". Apply within two minutes: /csaudit confirm "+token);
    }
    private static boolean protectedBlock(BlockSnapshot a,BlockSnapshot b) {
        if(a.state().contains("ceconomy:") || b.state().contains("ceconomy:")) return true;
        return !EssentialsConfig.AUDIT_BLOCK_ENTITIES.get() && (!a.blockEntity().isEmpty() || !b.blockEntity().isEmpty());
    }
    private int confirm(CommandSourceStack source,String token) throws CommandSyntaxException {
        var preview=previews.get(owner(source));
        if(preview==null || !preview.token().equals(token) || preview.expiry()<System.currentTimeMillis()) throw failure("Unknown or expired preview.");
        check(source,preview.permission()); var a=service();
        if(!a.healthy()) throw failure("Audit storage is unhealthy. Resolve /csaudit status errors before rollback.");
        String transaction=UUID.randomUUID().toString();
        if(busy.putIfAbsent(owner(source),transaction)!=null) throw failure("A recovery operation is already running for you.");
        previews.remove(owner(source));
        var intents=new ArrayList<AuditRecord>();
        for(var change:preview.changes()) intents.add(new AuditRecord(0,System.currentTimeMillis(),owner(source),source.getTextName(),preview.restore()?"restore_intent":"rollback_intent",
                change.dimension(),change.x(),change.y(),change.z(),"", "durable recovery intent",change.expected(),change.desired(),transaction));
        a.flush();
        a.store().append(intents).whenComplete((unused,error)->source.getServer().execute(()->{
            if(!Objects.equals(busy.get(owner(source)),transaction)) return;
            if(error!=null || AuditService.active()!=a || !allowed(source,preview.permission()) || !connected(source)) {
                busy.remove(owner(source)); source.sendFailure(Component.literal("Recovery did not start: storage, connection or permission changed.")); return;
            }
            jobs.add(new Job(source,preview.permission(),transaction,preview.restore(),preview.changes().iterator(),new int[3]));
            message(source,"Recovery batch "+transaction+" started. Restore a rollback with /csaudit restore "+transaction);
        }));
        return 1;
    }
    public void expire() {
        previews.values().removeIf(p->p.expiry()<System.currentTimeMillis());
        purgePreviews.values().removeIf(p->p.expiry()<System.currentTimeMillis());
        var audit=AuditService.active(); if(audit==null) return;
        // Limit ALL jobs together to 32 block changes per tick.
        int budget=32;
        var iterator=jobs.iterator();
        while(iterator.hasNext() && budget>0) {
            var job=iterator.next();
            if(!allowed(job.source(),job.permission()) || !connected(job.source()) || !audit.healthy()) {
                message(job.source(),"Recovery halted. Batch="+job.transaction()+"; applied="+job.counts()[0]); busy.remove(owner(job.source())); iterator.remove(); continue;
            }
            while(job.changes().hasNext() && budget-->0) apply(audit,job,job.changes().next());
            if(!job.changes().hasNext()) {
                message(job.source(),"Recovery finished: applied="+job.counts()[0]+", conflicts="+job.counts()[1]+", failures="+job.counts()[2]+"; batch="+job.transaction());
                busy.remove(owner(job.source())); iterator.remove();
            }
        }
    }
    private void apply(AuditService audit,Job job,RollbackPlan.Change change) {
        try {
            var level=job.source().getServer().getLevel(ResourceKey.create(Registries.DIMENSION,ResourceLocation.parse(change.dimension())));
            var pos=new BlockPos(change.x(),change.y(),change.z());
            var expected=BlockSnapshot.decode(change.expected()); var desired=BlockSnapshot.decode(change.desired());
            if(level==null || !level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos) || protectedBlock(expected,desired)
                    || !expected.equivalent(BlockSnapshot.capture(level,pos))) { job.counts()[1]++; return; }
            audit.applying(true);
            try {
                BlockRecovery.apply(level,pos,expected,desired); job.counts()[0]++;
            } finally { audit.applying(false); }
            var restoredEntity=level.getBlockEntity(pos); if(restoredEntity!=null) AuditService.baseline(restoredEntity);
            audit.record(level,pos,owner(job.source()),job.source().getTextName(),job.restore()?"restore":"rollback","", "applied",change.expected(),change.desired(),job.transaction());
        } catch(Exception failure) {
            job.counts()[2]++; com.mojang.logging.LogUtils.getLogger().error("CrimeAudit recovery failure in batch "+job.transaction(),failure);
            job.source().sendFailure(Component.literal("Block recovery failed at "+change.x()+","+change.y()+","+change.z()+": "+failure.getMessage()));
        }
    }
    private static boolean connected(CommandSourceStack source) {
        return !(source.getEntity() instanceof ServerPlayer p) || source.getServer().getPlayerList().getPlayer(p.getUUID())==p;
    }
    private <T> void async(CommandSourceStack source,String permission,CompletableFuture<T> work,Consumer<T> result) {
        long issuedGeneration=generation;
        // Cancellation is scoped to the issuing actor and preview type. Lookup responses and other
        // staff members' requests remain independent, and a fresh request gets a new cancellation token.
        var requests=permission.equals(PURGE)?purgeRequests:permission.equals(ROLLBACK)||permission.equals(RESTORE)?recoveryRequests:null;
        String actor=owner(source);
        UUID cancellation=requests==null?null:requests.computeIfAbsent(actor,ignored->UUID.randomUUID());
        work.whenComplete((value,error)->source.getServer().execute(()->{
            if(generation!=issuedGeneration || !allowed(source,permission) || !connected(source)) return;
            if(requests!=null && !cancellation.equals(requests.get(actor))) return;
            if(error!=null) source.sendFailure(Component.literal("Audit query failed; see /csaudit status and the server log."));
            else result.accept(value);
        }));
    }
    private static void display(CommandSourceStack source,List<AuditRecord> rows) {
        if(rows.isEmpty()) { message(source,"No matching audit records."); return; }
        send(source,title("Audit","ACTIVITY HISTORY • "+rows.size()+" records"));
        var time=java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss 'UTC'").withZone(java.time.ZoneOffset.UTC);
        for(var record:rows){
            String who=record.name().equals("#environment")?"Environment":record.name();
            String action=record.action().replace('_',' ');
            if(action.equals("block"))action=record.after().contains("minecraft:air")?"Block broken":record.before().contains("minecraft:air")?"Block placed":"Block updated";
            else action=action.isBlank()?"Activity":action.substring(0,1).toUpperCase(java.util.Locale.ROOT)+action.substring(1);
            var details=text("Record #"+record.id()+"\n"+java.time.Instant.ofEpochMilli(record.time())+"\nActor: "+who+" ("+record.actor()+")\nAction: "+record.action()+"\n"+shorten(record.details(),512)+"\nTransaction: "+record.transaction(),TEXT);
            send(source,text("  #"+record.id()+"  ",MUTED).append(text(who+" » ",ACCENT)).append(text(action,TEXT))
                .append(text("  •  "+time.format(java.time.Instant.ofEpochMilli(record.time()))+"  ",MUTED))
                .append(button("Details","/csaudit show "+record.id(),"Inspect before/after snapshots"))
                .withStyle(s->s.withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,details))));
            String target=record.target().replace("minecraft:","");
            send(source,text("    "+dimension(record.dimension())+"  "+record.x()+", "+record.y()+", "+record.z()+(target.isEmpty()?"":"  •  "+shorten(target,72)),MUTED));
        }
    }
    private static String lookupPage(Map<String,String> filters,int page){var copy=new java.util.TreeMap<>(filters);copy.put("page",Integer.toString(page));return "/csaudit lookup "+copy.entrySet().stream().map(e->e.getKey()+":"+e.getValue()).collect(java.util.stream.Collectors.joining(" "));}
    private static String shorten(String value,int limit) { return value.length()<=limit?value:value.substring(0,limit)+" … [full snapshot in audit.sqlite]"; }
    public boolean inspect(ServerPlayer player,BlockPos pos) {
        if(!inspectors.contains(player.getUUID())) return false;
        if(!allowed(player.createCommandSourceStack(),INSPECT)) { inspectors.remove(player.getUUID()); return false; }
        long now=System.currentTimeMillis();
        if(now-inspectionCooldown.getOrDefault(player.getUUID(),0L)<500) return true;
        inspectionCooldown.put(player.getUUID(),now); var audit=AuditService.active(); if(audit==null) return false;
        audit.flush();
        async(player.createCommandSourceStack(),INSPECT,audit.store().query(new AuditQuery(0,null,null,player.serverLevel().dimension().location().toString(),pos.getX(),pos.getY(),pos.getZ(),null,null,null,5,0)),
                rows->display(player.createCommandSourceStack(),rows)); return true;
    }
    public void clearPreviews() { generation++; previews.clear(); purgePreviews.clear(); recoveryRequests.clear(); purgeRequests.clear(); quarantine.clear(); }
    public void shutdown() { clearPreviews(); inspectors.clear(); inspectionCooldown.clear(); busy.clear(); jobs.clear(); purging=false; }
    public void logout(ServerPlayer player) { inspectors.remove(player.getUUID()); inspectionCooldown.remove(player.getUUID()); String actor=player.getUUID().toString(); previews.remove(actor); purgePreviews.remove(actor); recoveryRequests.remove(actor); purgeRequests.remove(actor); }
}
