package uk.co.crimecraft.crimeserveressentials.module.audit;

import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import static net.minecraft.commands.Commands.*;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.*;

final class AuditQuarantineCommands {
    static final String VIEW = "crimeserveressentials.audit.quarantine.view", EXPORT = "crimeserveressentials.audit.quarantine.export", ACK = "crimeserveressentials.audit.quarantine.acknowledge";
    private final PermissionService permissions;
    private final Set<String> pending = new HashSet<>();
    private final Map<String, Long> cooldowns = new HashMap<>();
    private long generation;
    AuditQuarantineCommands(PermissionService permissions) { this.permissions = permissions; }
    boolean allowed(CommandSourceStack source) { return has(source, VIEW); }
    private boolean has(CommandSourceStack source, String node) { return EssentialsConfig.AUDIT_ENABLED.get() && permissions.has(source, node); }
    private void require(CommandSourceStack source, String node) throws CommandSyntaxException {
        if (!has(source, VIEW) || !has(source, node)) throw uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.error("Missing quarantine permission.");
    }
    LiteralArgumentBuilder<CommandSourceStack> branch() {
        var root = literal("quarantine").requires(this::allowed).executes(c -> list(c.getSource(), 1, false));
        root.then(literal("list").executes(c -> list(c.getSource(), 1, false)).then(argument("page", IntegerArgumentType.integer(1,1000000)).executes(c -> list(c.getSource(), IntegerArgumentType.getInteger(c,"page"), false))));
        root.then(literal("all").executes(c -> list(c.getSource(),1,true)).then(argument("page", IntegerArgumentType.integer(1,1000000)).executes(c -> list(c.getSource(),IntegerArgumentType.getInteger(c,"page"),true))));
        root.then(literal("export").requires(s -> has(s,EXPORT)).then(argument("id",LongArgumentType.longArg(1)).executes(c -> export(c.getSource(),LongArgumentType.getLong(c,"id")))));
        root.then(literal("acknowledge").requires(s -> has(s,ACK)).then(argument("id",LongArgumentType.longArg(1)).then(argument("reason",StringArgumentType.greedyString()).executes(c -> acknowledge(c.getSource(),LongArgumentType.getLong(c,"id"),StringArgumentType.getString(c,"reason"))))));
        return root;
    }
    private int list(CommandSourceStack source, int page, boolean all) throws CommandSyntaxException {
        return request(source, VIEW, (store, authorized) -> store.listQuarantine(page, all), rows -> {
            send(source, title("Audit", "QUARANTINE • page " + page));
            for (var row : rows.stream().limit(8).toList()) {
                send(source, text("#"+row.id()+" • "+row.records()+" records • "+(row.acknowledged()==0?"unreviewed":"acknowledged")+" • "+row.reason(), TEXT));
                send(source, text("  Transaction: "+row.transaction()+" • payload: "+row.bytes()+" bytes", MUTED));
                if (row.acknowledged()!=0) send(source,text("  Reviewed by "+row.actor()+": "+row.review(),MUTED));
            }
            if (rows.isEmpty()) send(source,text("No quarantine entries on this page.",MUTED));
            String command = "/csaudit quarantine " + (all?"all":"list") + " ";
            if (page>1) send(source,button("Previous",command+(page-1),"Previous quarantine page"));
            if (rows.size()>8) send(source,button("Next",command+(page+1),"Next quarantine page"));
        });
    }
    private int export(CommandSourceStack source,long id) throws CommandSyntaxException {
        return request(source,EXPORT,(store,authorized)->store.exportQuarantine(id,authorized), result -> {
            send(source,notice("Audit","Exported to world/crimeserveressentials/audit-exports/"+result.filename()));
            send(source,text("SHA-256: "+result.sha256()+" • "+(result.payload()?"raw evidence included":"metadata only; no captured payload"),MUTED));
        });
    }
    private int acknowledge(CommandSourceStack source,long id,String reason) throws CommandSyntaxException {
        require(source,ACK);
        if(reason.isBlank()||reason.length()>256) throw uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.error("Review reason must be 1-256 characters.");
        String actor=source.getEntity()==null?source.getTextName():source.getTextName()+" ("+source.getEntity().getUUID()+")";
        return request(source,ACK,(store,authorized)->store.acknowledgeQuarantine(id,actor,reason,authorized), applied -> send(source,notice("Audit",applied?"Quarantine #"+id+" acknowledged. Evidence retained; session failure counters remain.":"Entry missing, already acknowledged, or access changed.")));
    }
    private boolean connected(CommandSourceStack source) { return !(source.getEntity() instanceof ServerPlayer player) || source.getServer().getPlayerList().getPlayer(player.getUUID())==player; }
    private <T> int request(CommandSourceStack source,String node,BiFunction<AuditStore,Callable<Boolean>,CompletableFuture<T>> work,Consumer<T> reply) throws CommandSyntaxException {
        require(source,node); var audit=AuditService.active();
        if(audit==null) throw uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.error("Audit storage unavailable.");
        String key=source.getEntity()==null?"console":source.getEntity().getUUID().toString(); long now=System.nanoTime(), epoch=generation;
        if(pending.contains(key)||now<cooldowns.getOrDefault(key,0L)) throw uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.error("Wait for the current quarantine request or one second between requests.");
        pending.add(key); cooldowns.put(key,now+TimeUnit.SECONDS.toNanos(1));
        Callable<Boolean> authorized=()->{
            var result=new CompletableFuture<Boolean>();
            source.getServer().execute(()->result.complete(generation==epoch&&AuditService.active()==audit&&connected(source)&&has(source,VIEW)&&has(source,node)));
            try{return result.get(10,TimeUnit.SECONDS);}catch(TimeoutException stopped){return false;}
        };
        work.apply(audit.store(),authorized).whenComplete((result,failure)->source.getServer().execute(()->{
            if(generation!=epoch||AuditService.active()!=audit)return; pending.remove(key);
            if(!connected(source)||!has(source,VIEW)||!has(source,node))return;
            if(failure!=null)send(source,error("Quarantine request failed. Check storage status and server logs."));else reply.accept(result);
        }));
        return 1;
    }
    void clear() { generation++; pending.clear(); cooldowns.clear(); }
}
