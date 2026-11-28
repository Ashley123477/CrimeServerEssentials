package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.players.*;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import static uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.*;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.title;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.text;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.send;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.AMBER;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.CYAN;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.TEXT;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.RED;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.MUTED;

public final class ModerationCommands {
    private final PermissionService permissions;private final BooleanSupplier enabled;
    private final uk.co.crimecraft.crimeserveressentials.module.utility.history.HistoryService history;
    public ModerationCommands(PermissionService permissions,BooleanSupplier enabled){this.permissions=permissions;this.enabled=enabled;history=new uk.co.crimecraft.crimeserveressentials.module.utility.history.HistoryService(permissions,enabled);}
    private boolean has(CommandSourceStack s,String name){return enabled.getAsBoolean()&&permissions.has(s,Permissions.PREFIX+name);}
    public void register(CommandDispatcher<CommandSourceStack> dispatcher){
        dispatcher.register(Commands.literal("punishments").requires(s->has(s,"warnings")&&has(s,"warnings.gui"))
                .executes(c->openHistory(c.getSource(),null)).then(Commands.argument("target",StringArgumentType.word()).executes(c->openHistory(c.getSource(),StringArgumentType.getString(c,"target")))));
        dispatcher.register(Commands.literal("dossier").requires(s->has(s,"warnings")&&has(s,"warnings.gui"))
                .executes(c->openHistory(c.getSource(),null)).then(Commands.argument("target",StringArgumentType.word()).executes(c->openHistory(c.getSource(),StringArgumentType.getString(c,"target")))));
        new StaffNoteCommands(permissions,enabled).register(dispatcher);
        for(String name:List.of("ban","banip")){
            CommandRoots.remove(dispatcher.getRoot(),name);
            if(name.equals("banip"))CommandRoots.remove(dispatcher.getRoot(),"ban-ip");
            dispatcher.register(Commands.literal(name).requires(s->has(s,name)).then(Commands.argument("target",StringArgumentType.word())
                    .executes(c->ban(c.getSource(),name,StringArgumentType.getString(c,"target"),null,"Permanently banned"))
                    .then(Commands.argument("reason",StringArgumentType.greedyString()).executes(c->ban(c.getSource(),name,StringArgumentType.getString(c,"target"),null,StringArgumentType.getString(c,"reason"))))));
        }
        dispatcher.register(Commands.literal("ban-ip").requires(s->has(s,"banip")).redirect(dispatcher.getRoot().getChild("banip")));
        dispatcher.register(Commands.literal("warn").requires(s->has(s,"warn"))
                .then(Commands.argument("target",StringArgumentType.word()).then(Commands.argument("reason",StringArgumentType.greedyString())
                        .executes(c->warn(c.getSource(),StringArgumentType.getString(c,"target"),StringArgumentType.getString(c,"reason"))))));
        dispatcher.register(Commands.literal("warnings").requires(s->has(s,"warnings"))
                .then(Commands.argument("target",StringArgumentType.word()).executes(c->warnings(c.getSource(),StringArgumentType.getString(c,"target"),1))
                        .then(Commands.literal("gui").requires(s->has(s,"warnings.gui")).executes(c->openHistory(c.getSource(),StringArgumentType.getString(c,"target"))))
                        .then(Commands.argument("page",IntegerArgumentType.integer(1)).executes(c->warnings(c.getSource(),StringArgumentType.getString(c,"target"),IntegerArgumentType.getInteger(c,"page"))))));
        for(String name:List.of("tempban","tempbanip"))dispatcher.register(Commands.literal(name).requires(s->has(s,name))
                .then(Commands.argument("target",StringArgumentType.word()).then(Commands.argument("duration",StringArgumentType.word())
                        .executes(c->ban(c.getSource(),name,StringArgumentType.getString(c,"target"),StringArgumentType.getString(c,"duration"),"Temporarily banned"))
                        .then(Commands.argument("reason",StringArgumentType.greedyString()).executes(c->ban(c.getSource(),name,StringArgumentType.getString(c,"target"),StringArgumentType.getString(c,"duration"),StringArgumentType.getString(c,"reason")))))));
        for(String name:List.of("unban","unbanip"))dispatcher.register(Commands.literal(name).requires(s->has(s,name))
                .then(Commands.argument("target",StringArgumentType.word()).executes(c->unban(c.getSource(),name,StringArgumentType.getString(c,"target")))));
    }
    public void registerEvents(net.neoforged.bus.api.IEventBus bus){history.registerEvents(bus);}
    private int openHistory(CommandSourceStack source,String target)throws CommandSyntaxException{
        if(!has(source,"warnings")||!has(source,"warnings.gui"))throw error("You do not have permission to do that.");history.open(source.getPlayerOrException(),target);return 1;
    }
    int warn(CommandSourceStack source,String target,String reason)throws CommandSyntaxException{
        if(!has(source,"warn"))throw error("You do not have permission to do that.");
        if(reason.isBlank()||reason.length()>256)throw error("Reason must be 1-256 characters.");
        var profile=profile(source.getServer(),target);var player=source.getServer().getPlayerList().getPlayer(profile.getId());
        if(exempt(profile.getId(),player,"warn.exempt"))throw error("That player is protected from warnings.");
        ModerationHistory.record(source,profile.getId(),"warn",reason,0);
        if(player!=null)player.sendSystemMessage(title("CRIME","Warning").append(text("\n"+reason,AMBER)));
        return reply(source,"Warning recorded for "+profile.getName()+".");
    }
    int warnings(CommandSourceStack source,String target,int page)throws CommandSyntaxException{
        if(!has(source,"warnings"))throw error("You do not have permission to do that.");
        var profile=profile(source.getServer(),target);var history=ModerationHistory.entries(AdminData.get(source.getServer()),profile.getId());
        int pages=Math.max(1,(history.size()+7)/8);if(page<1||page>pages)throw error("Page must be between 1 and "+pages+".");
        send(source,title("CRIME","History • "+profile.getName()+" • "+page+" / "+pages));
        for(int offset=(page-1)*8;offset<Math.min(history.size(),page*8);offset++){
            var entry=history.getCompound(history.size()-1-offset);long expiry=entry.getLong("expires");
            String until=expiry==Long.MAX_VALUE?"; indefinite":expiry>0?"; until "+java.time.Instant.ofEpochMilli(expiry):"";
            var detail=Component.literal(java.time.Instant.ofEpochMilli(entry.getLong("time"))+" | "+entry.getString("staff")+until);
            send(source,text(entry.getString("action").toUpperCase(java.util.Locale.ROOT),CYAN).append(text(" • "+entry.getString("reason"),TEXT))
                    .withStyle(style->style.withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,detail))));
        }
        if(pages>1) {
            var navigation=Component.empty();
            if(page>1)navigation.append(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.button("Previous","/warnings "+target+" "+(page-1),"Previous history page"));
            if(page<pages)navigation.append(" ").append(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.button("Next","/warnings "+target+" "+(page+1),"Next history page"));
            send(source,navigation);
        }
        return 1;
    }
    private int ban(CommandSourceStack source,String name,String target,String time,String reason)throws CommandSyntaxException{
        if(!has(source,name))throw error("You do not have permission to do that.");if(reason.isBlank()||reason.length()>256)throw error("Reason must be 1-256 characters.");
        var players=source.getServer().getPlayerList();var expires=time==null?null:new Date(System.currentTimeMillis()+duration(time));var now=new Date();
        long expiry=expires==null?Long.MAX_VALUE:expires.getTime();String expiryText=expires==null?"permanent":expires.toInstant().toString();
        try{
            if(name.equals("tempban")||name.equals("ban")){
                var profile=profile(source.getServer(),target);var player=players.getPlayer(profile.getId());
                if(exempt(profile.getId(),player,name+".exempt"))throw error("That player is protected from this ban.");
                if(players.getBans().get(profile)!=null)throw error("An existing ban must be removed first; no permanent ban was shortened.");
                BanListEdits.replace(players.getBans(),profile,new UserBanListEntry(profile,now,source.getTextName(),expires,reason));
                ModerationHistory.record(source,profile.getId(),name,reason,expiry);
                if(player!=null)player.connection.disconnect(title("CRIME","Banned").append(text("\n"+reason,RED)).append(text("\nDuration: "+expiryText,MUTED)));
            }else{
                String ip=address(source,target);
                for(var p:players.getPlayers())if(p.getIpAddress().equals(ip)&&permissions.has(p,Permissions.PREFIX+name+".exempt"))throw error("A player at that address is protected from IP bans.");
                if(players.getIpBans().get(ip)!=null)throw error("An existing IP ban must be removed first.");
                BanListEdits.replace(players.getIpBans(),ip,new IpBanListEntry(ip,now,source.getTextName(),expires,reason));
                AdminData.get(source.getServer()).ipSubjects(ip,players.getPlayers().stream().filter(p->p.getIpAddress().equals(ip)).map(p->p.getUUID()).toList());
                for(var p:players.getPlayers())if(p.getIpAddress().equals(ip))ModerationHistory.record(source,p.getUUID(),name,reason,expiry);
                for(var p:List.copyOf(players.getPlayers()))if(p.getIpAddress().equals(ip))p.connection.disconnect(title("CRIME","Banned").append(text("\n"+reason,RED)).append(text("\nDuration: "+expiryText,MUTED)));
            }
        }catch(java.io.IOException e){throw error("Ban persistence failed; check server disk/logs before retrying.");}
        com.mojang.logging.LogUtils.getLogger().info("{} issued {} ({})",source.getTextName(),name,expiryText);
        return reply(source,"Ban applied ("+expiryText+").");
    }
    private int unban(CommandSourceStack source,String name,String target)throws CommandSyntaxException{
        if(!has(source,name))throw error("You do not have permission to do that.");var players=source.getServer().getPlayerList();
        try{if(name.equals("unban")){var profile=profile(source.getServer(),target);if(players.getBans().get(profile)==null)throw error("Player is not banned.");BanListEdits.replace(players.getBans(),profile,null);ModerationHistory.record(source,profile.getId(),name,"Ban removed",0);}
            else{String ip=address(source,target);if(players.getIpBans().get(ip)==null)throw error("Address is not banned.");BanListEdits.replace(players.getIpBans(),ip,null);
                var data=AdminData.get(source.getServer());var subjects=new HashSet<>(data.ipSubjects(ip));for(var p:players.getPlayers())if(p.getIpAddress().equals(ip))subjects.add(p.getUUID());
                for(var id:subjects)ModerationHistory.record(source,id,name,"IP ban removed",0);data.ipSubjects(ip,List.of());}}
        catch(java.io.IOException e){throw error("Unban persistence failed; check server disk/logs.");}return reply(source,"Ban removed.");
    }
    /** Exemptions hold for offline targets too; if LuckPerms cannot answer, refuse rather than assume unprotected. */
    private boolean exempt(UUID target,net.minecraft.server.level.ServerPlayer online,String node)throws CommandSyntaxException{
        return permissions.targetHas(target,online,Permissions.PREFIX+node)
                .orElseThrow(()->error("Could not verify that player's protections with LuckPerms; nothing was changed. Try again."));
    }
    private static String address(CommandSourceStack source,String target)throws CommandSyntaxException{
        var p=source.getServer().getPlayerList().getPlayerByName(target);if(p!=null)return p.getIpAddress();
        try{return com.google.common.net.InetAddresses.forString(target).getHostAddress();}catch(IllegalArgumentException e){throw error("Use an online player or a literal IPv4/IPv6 address; no hostname lookup is performed.");}
    }
}
