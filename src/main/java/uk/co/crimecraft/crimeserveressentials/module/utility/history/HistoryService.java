package uk.co.crimecraft.crimeserveressentials.module.utility.history;

import java.util.*;
import java.util.function.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.ListTag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import uk.co.crimecraft.crimeserveressentials.module.utility.*;

/** Read-only paged history. Every request rechecks current LuckPerms permissions. */
public final class HistoryService {
    public static final List<String> FILTERS=List.of("all","active","notes","warn","mute","ban","freeze","removals");
    private static HistoryService active;
    private final PermissionService permissions;private final BooleanSupplier enabled;private final LongSupplier clock;
    private final Map<UUID,Session> sessions=new HashMap<>();private final Map<UUID,Long> lastOpen=new HashMap<>();
    private static final class Session {
        final UUID token=UUID.randomUUID();final long expires;UUID target;String label="",query="",filter="all";int page;long lastRequest;
        Session(long now){expires=now+600_000_000_000L;lastRequest=now-250_000_000L;}
    }
    public HistoryService(PermissionService permissions,BooleanSupplier enabled){this(permissions,enabled,System::nanoTime);}
    HistoryService(PermissionService permissions,BooleanSupplier enabled,LongSupplier clock){this.permissions=permissions;this.enabled=enabled;this.clock=clock;active=this;}
    static HistoryService active(){return active;}
    private boolean allowed(ServerPlayer p){return enabled.getAsBoolean()&&permissions.has(p,Permissions.PREFIX+"warnings")&&permissions.has(p,Permissions.PREFIX+"warnings.gui");}
    public void open(ServerPlayer player,String target)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
        if(!allowed(player))throw CommandSupport.error("You need warnings and warnings.gui permissions.");
        if(!player.connection.hasChannel(HistoryPayload.TYPE))throw CommandSupport.error("Install Crime Server Essentials on your client, or use /warnings <player> [page].");
        var payload=start(player,target);if(payload!=null)PacketDistributor.sendToPlayer(player,payload);
    }
    HistoryPayload start(ServerPlayer player,String target)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
        if(!allowed(player))throw CommandSupport.error("You do not have permission to view punishment history.");
        long now=clock.getAsLong();Long previous=lastOpen.get(player.getUUID());if(previous!=null&&now-previous<1_000_000_000L)throw CommandSupport.error("Wait 1 second before reopening punishment history.");
        var session=new Session(now);if(target!=null&&!target.isBlank())select(player,session,target);
        sessions.put(player.getUUID(),session);lastOpen.put(player.getUUID(),now);return snapshot(player,session,true,"");
    }
    private void select(ServerPlayer player,Session session,String name)throws com.mojang.brigadier.exceptions.CommandSyntaxException{
        if(name.length()>48)throw CommandSupport.error("Use a player name or UUID.");
        var profile=CommandSupport.profile(player.getServer(),name);session.target=profile.getId();session.label=profile.getName();session.page=0;
    }
    HistoryPayload handle(ServerPlayer player,HistoryPayload.Action action){
        var session=sessions.get(player.getUUID());if(session==null||!session.token.equals(action.token()))return null;
        if(action.action().equals("close")){sessions.remove(player.getUUID());return null;}
        long now=clock.getAsLong();
        if(!allowed(player)||now>=session.expires){sessions.remove(player.getUUID());return new HistoryPayload(session.token,false,false,"","","all",0,0,List.of(),"History session expired or permission was removed.");}
        if(now-session.lastRequest<250_000_000L)return null;session.lastRequest=now;
        try{
            switch(action.action()){
                case "target"->select(player,session,action.value());
                case "query"->{if(action.value().length()>64)return null;session.query=action.value();session.page=0;}
                case "filter"->{if(!FILTERS.contains(action.value()))return null;session.filter=action.value();session.page=0;}
                case "page"->{if(action.page()<0||action.page()>199)return null;session.page=action.page();}
                case "notehistory"->{
                    if(session.target==null||!permissions.has(player,Permissions.PREFIX+"dossier.notes"))throw CommandSupport.error("Missing dossier.notes permission or player selection.");
                    UUID noteId;
                    try { noteId=UUID.fromString(action.value());StaffNotes.find(AdminData.get(player.getServer()),session.target,noteId); }
                    catch(IllegalArgumentException invalid){throw CommandSupport.error("Unknown note ID for this player.");}
                    player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(),"staffnote history "+session.target+" "+noteId);
                    return snapshot(player,session,false,"Note history sent to chat. Close this screen to view it.");
                }
                case "audit", "snapshots"->{
                    if(session.target==null)throw CommandSupport.error("Load a player first.");
                    boolean audit=action.action().equals("audit");
                    String node=audit?"audit.lookup":"snapshots.view";
                    if(!permissions.has(player,Permissions.PREFIX+node))throw CommandSupport.error("Missing "+node+" permission.");
                    String command=audit?"csaudit lookup scope:all time:10080 user:"+session.target:"snapshots list "+session.target;
                    player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(),command);
                    return snapshot(player,session,false,"Results sent to chat. Close this screen to view them.");
                }
                case "refresh"->{}
                default->{return null;}
            }
            return snapshot(player,session,false,"");
        }catch(com.mojang.brigadier.exceptions.CommandSyntaxException error){return snapshot(player,session,false,error.getRawMessage().getString());}
    }
    private HistoryPayload snapshot(ServerPlayer player,Session session,boolean open,String feedback){
        List<HistoryPayload.Entry> entries=List.of();
        if(session.target!=null){
            var data=AdminData.get(player.getServer());
            if(session.filter.equals("active"))entries=activeRestrictions(player,session.target,session.query);
            else if(session.filter.equals("notes")){
                if(permissions.has(player,Permissions.PREFIX+"dossier.notes"))entries=notes(StaffNotes.entries(data,session.target),session.query);
                else feedback="Missing dossier.notes permission.";
            }else entries=filter(ModerationHistory.entries(data,session.target),session.query,session.filter);
        }
        session.page=Math.min(session.page,Math.max(0,(entries.size()-1)/HistoryPayload.PAGE_SIZE));int from=session.page*HistoryPayload.PAGE_SIZE,to=Math.min(entries.size(),from+HistoryPayload.PAGE_SIZE);
        return new HistoryPayload(session.token,open,true,session.label,session.query,session.filter,session.page,entries.size(),List.copyOf(entries.subList(from,to)),feedback);
    }
    private List<HistoryPayload.Entry> activeRestrictions(ServerPlayer viewer,UUID target,String query){
        var server=viewer.getServer();var result=new ArrayList<HistoryPayload.Entry>();long now=System.currentTimeMillis();
        var list=server.getPlayerList();
        var profile=new com.mojang.authlib.GameProfile(target,"");
        var bans=list.getBans();
        if(bans!=null&&bans.isBanned(profile)){
            var ban=bans.get(profile);
            if(ban!=null)result.add(new HistoryPayload.Entry("active-ban",bound(ban.getSource(),128),bound(ban.getReason(),256),ban.getCreated().getTime(),ban.getExpires()==null?Long.MAX_VALUE:ban.getExpires().getTime()));
        }
        var saved=AdminData.get(server).player(target);long until=saved.getLong("mutedUntil");
        if(uk.co.crimecraft.crimeserveressentials.EssentialsConfig.CHAT_ENABLED.get()&&until>now)
            result.add(new HistoryPayload.Entry("active-mute","Server","Public chat and private messaging restricted",now,until));
        var online=list.getPlayer(target);
        if(online!=null&&PlayerState.frozen(online))result.add(new HistoryPayload.Entry("active-freeze","Server","Session freeze currently enforced",now,PlayerState.freezeUntil(online)));
        String needle=query.toLowerCase(Locale.ROOT);
        return result.stream().filter(e->(e.action()+" "+e.staff()+" "+e.reason()).toLowerCase(Locale.ROOT).contains(needle)).toList();
    }
    static List<HistoryPayload.Entry> notes(ListTag notes,String query){
        var result=new ArrayList<HistoryPayload.Entry>();String needle=query.toLowerCase(Locale.ROOT);
        for(int i=notes.size()-1;i>=0;i--){
            var note=notes.getCompound(i);String status=StaffNotes.status(note);
            boolean matches=needle.isEmpty()||(note.getString("reason")+" "+StaffNotes.currentText(note)+" "+note.getString("staff")+" "+status+" "+note.getUUID("noteId")).toLowerCase(Locale.ROOT).contains(needle);
            var revisions=note.getList("revisions",net.minecraft.nbt.Tag.TAG_COMPOUND);
            for(int r=0;!matches&&r<revisions.size();r++){
                var revision=revisions.getCompound(r);
                matches=(revision.getString("text")+" "+revision.getString("reason")+" "+revision.getString("staff")).toLowerCase(Locale.ROOT).contains(needle);
            }
            if(!matches)continue;
            result.add(new HistoryPayload.Entry(status.equals("original")?"note":"note-"+status,bound(note.getString("staff"),128),bound(StaffNotes.currentText(note),256),note.getLong("time"),0,note.getUUID("noteId").toString()));
        }
        return result;
    }
    static List<HistoryPayload.Entry> filter(ListTag history,String query,String filter){
        var result=new ArrayList<HistoryPayload.Entry>();String needle=query.toLowerCase(Locale.ROOT);
        for(int i=history.size()-1;i>=0;i--){var tag=history.getCompound(i);String action=tag.getString("action");
            boolean included=switch(filter){case "all"->true;case "warn"->action.equals("warn");case "mute"->action.contains("mute");case "ban"->action.contains("ban");case "freeze"->action.contains("freeze");case "removals"->action.startsWith("un")||action.endsWith("-expired");default->false;};
            String staff=tag.getString("staff"),reason=tag.getString("reason");if(included&&(action+" "+staff+" "+reason).toLowerCase(Locale.ROOT).contains(needle))result.add(new HistoryPayload.Entry(bound(action,32),bound(staff,128),bound(reason,256),tag.getLong("time"),tag.getLong("expires")));
        }
        return result;
    }
    private static String bound(String text,int limit){return text.length()<=limit?text:text.substring(0,limit);}
    public void registerEvents(IEventBus bus){
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{sessions.remove(e.getEntity().getUUID());lastOpen.remove(e.getEntity().getUUID());});
        bus.addListener((ServerStoppedEvent e)->{sessions.clear();lastOpen.clear();});
    }
}
