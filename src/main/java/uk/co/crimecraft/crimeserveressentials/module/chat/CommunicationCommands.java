package uk.co.crimecraft.crimeserveressentials.module.chat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.*;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BaseCommandBlock;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import uk.co.crimecraft.crimeserveressentials.module.utility.*;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.*;

public final class CommunicationCommands {
    private static CommunicationCommands active;
    static final Set<String> MUTED_CHAT_COMMANDS=Set.of("me","say","teammsg","tm");
    private final ChatService service;
    private final java.util.function.LongSupplier clock;
    private final java.util.function.BooleanSupplier expiryNotices;
    private final Map<UUID,Long> lastMessage=new HashMap<>();
    private final Map<UUID,UUID> replyTargets=new HashMap<>();
    public CommunicationCommands(ChatService service){this(service,System::currentTimeMillis,()->uk.co.crimecraft.crimeserveressentials.EssentialsConfig.RESTRICTION_EXPIRY_NOTICES.get());}
    CommunicationCommands(ChatService service,java.util.function.LongSupplier clock,java.util.function.BooleanSupplier expiryNotices){this.service=service;this.clock=clock;this.expiryNotices=expiryNotices;active=this;}
    private boolean has(CommandSourceStack s,String name){
        return service.has(s,Permissions.PREFIX+name) || name.equals("msg") && service.enabled()
                && !(s.getEntity() instanceof ServerPlayer) && s.source instanceof BaseCommandBlock && s.hasPermission(2);
    }
    private void require(CommandSourceStack s,String name)throws CommandSyntaxException{if(!has(s,name))throw error("You do not have permission to do that.");}
    private com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> root(String name){return Commands.literal(name).requires(s->has(s,name));}
    public void register(CommandDispatcher<CommandSourceStack> dispatcher){
        for(String alias:List.of("reply","r"))dispatcher.register(Commands.literal(alias).requires(s->has(s,"reply")&&has(s,"msg"))
                .then(Commands.argument("message",StringArgumentType.greedyString()).executes(c->replyMessage(c.getSource(),StringArgumentType.getString(c,"message")))));
        for(String alias:List.of("msg","tell","w")){
            uk.co.crimecraft.crimeserveressentials.module.utility.CommandRoots.remove(dispatcher.getRoot(),alias);
            // Accept UUID literals as before; getPlayers resolves selectors to player recipients only.
            dispatcher.register(Commands.literal(alias).requires(s->has(s,"msg")).then(Commands.argument("player",EntityArgument.entities()).then(Commands.argument("message",StringArgumentType.greedyString()).executes(c->{
                require(c.getSource(),"msg");
                return messages(c.getSource(),EntityArgument.getPlayers(c,"player"),StringArgumentType.getString(c,"message"));
            }))));
        }
        for(String name:List.of("msgtoggle","socialspy"))dispatcher.register(root(name).executes(c->{require(c.getSource(),name);var player=c.getSource().getPlayerOrException();var data=AdminData.get(player.getServer());boolean value=!data.flag(player.getUUID(),name);data.flag(player.getUUID(),name,value);
            uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.send(c.getSource(),uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.state(
                    name.equals("msgtoggle")?"Incoming messages":"Social spy",player.getGameProfile().getName(),name.equals("msgtoggle")?!value:value));return 1;}));
        dispatcher.register(root("ignore").then(Commands.argument("player",StringArgumentType.word()).executes(c->ignore(c.getSource(),StringArgumentType.getString(c,"player"),null,false))
                .then(Commands.argument("duration",StringArgumentType.word()).executes(c->ignore(c.getSource(),StringArgumentType.getString(c,"player"),StringArgumentType.getString(c,"duration"),false)))));
        dispatcher.register(Commands.literal("unignore").requires(s->has(s,"ignore")).then(Commands.argument("player",StringArgumentType.word()).executes(c->ignore(c.getSource(),StringArgumentType.getString(c,"player"),null,true))));
        dispatcher.register(root("mute").then(Commands.argument("player",StringArgumentType.word()).executes(c->mute(c.getSource(),StringArgumentType.getString(c,"player"),null))
                .then(Commands.argument("duration",StringArgumentType.word()).executes(c->mute(c.getSource(),StringArgumentType.getString(c,"player"),StringArgumentType.getString(c,"duration")))
                        .then(Commands.argument("reason",StringArgumentType.greedyString()).executes(c->mute(c.getSource(),StringArgumentType.getString(c,"player"),StringArgumentType.getString(c,"duration"),StringArgumentType.getString(c,"reason")))))));
        dispatcher.register(Commands.literal("unmute").requires(s->has(s,"mute")).then(Commands.argument("player",StringArgumentType.word()).executes(c->mute(c.getSource(),StringArgumentType.getString(c,"player"),"off"))));
    }
    int message(CommandSourceStack source,String who,String text)throws CommandSyntaxException{
        require(source,"msg");return messages(source,List.of(online(source.getServer(),who)),text);
    }
    private int messages(CommandSourceStack source,Collection<ServerPlayer> targets,String text)throws CommandSyntaxException{
        require(source,"msg");var sender=source.getEntity() instanceof ServerPlayer player?player:null;
        if(text.isBlank()||text.length()>256)throw error("Message must be 1-256 characters.");
        if(sender!=null&&muted(sender))throw error("You are muted.");var data=AdminData.get(source.getServer());
        var receivers=new ArrayList<ServerPlayer>();
        for(var receiver:new LinkedHashSet<>(targets)) {
            // Quest rewards may run as their own recipient; retain self-skipping for batches.
            if(sender==receiver&&targets.size()>1)continue;
            if(sender!=null&&PlayerState.hiddenFrom(receiver,sender)) {if(targets.size()==1)throw error("Player is not online.");continue;}
            if(data.flag(receiver.getUUID(),"msgtoggle")||sender!=null&&(ignored(receiver,sender)||ignored(sender,receiver))) {
                if(targets.size()==1)throw error("That player is not accepting messages from you.");continue;
            }
            receivers.add(receiver);
        }
        if(receivers.isEmpty())throw error("No matching players are accepting messages.");
        long now=System.nanoTime();
        if(sender!=null) {
            var previous=lastMessage.get(sender.getUUID());if(previous!=null&&now-previous<1_000_000_000L)throw error("Wait 1 second between private messages.");
            lastMessage.put(sender.getUUID(),now);
        }
        var body=sender==null?StyledText.parse(text,service.has(source,Permissions.CHAT_COLOR),service.has(source,Permissions.CHAT_FORMAT)):service.message(sender,text);
        var senderName=sender==null?source.getDisplayName():service.name(sender);
        for(var receiver:receivers) {
            var message=Component.empty().append(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.badge("CRIME • PM"))
                .append(senderName.copy()).append(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.text(" → ",uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.CYAN))
                .append(service.name(receiver)).append(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.text(" » ",uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.MUTED)).append(body.copy());
            if(sender!=null&&sender!=receiver) {
                sender.sendSystemMessage(message);
                replyTargets.put(sender.getUUID(),receiver.getUUID());replyTargets.put(receiver.getUUID(),sender.getUUID());
            }
            receiver.sendSystemMessage(message);
            for(var spy:source.getServer().getPlayerList().getPlayers())if(spy!=sender&&spy!=receiver&&service.has(spy,Permissions.PREFIX+"socialspy")&&data.flag(spy.getUUID(),"socialspy"))spy.sendSystemMessage(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.text("[SPY] ",uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.CYAN).append(message));
        }
        if(sender==null)reply(source,"Private message sent to "+receivers.size()+" player(s).");
        return receivers.size();
    }
    int replyMessage(CommandSourceStack source,String text)throws CommandSyntaxException{
        require(source,"reply");require(source,"msg");var sender=source.getPlayerOrException();var target=replyTargets.get(sender.getUUID());
        if(target==null)throw error("There is nobody to reply to in this session.");
        return message(source,target.toString(),text);
    }
    private int ignore(CommandSourceStack source,String name,String time,boolean remove)throws CommandSyntaxException{
        require(source,"ignore");var p=source.getPlayerOrException();var profile=profile(source.getServer(),name);if(profile.getId().equals(p.getUUID()))throw error("You cannot ignore yourself.");
        var data=AdminData.get(source.getServer());var owner=data.player(p.getUUID());var ignored=owner.getCompound("ignored");
        for(String key:List.copyOf(ignored.getAllKeys()))if(ignored.getLong(key)<=System.currentTimeMillis())ignored.remove(key);
        if(!remove&&!ignored.contains(profile.getId().toString())&&ignored.size()>=256)throw error("Maximum 256 ignored players; unignore someone first.");
        if(remove)ignored.remove(profile.getId().toString());else ignored.putLong(profile.getId().toString(),time==null?Long.MAX_VALUE:System.currentTimeMillis()+duration(time));
        owner.put("ignored",ignored);data.setDirty();return reply(source,profile.getName()+(remove?" unignored.":" ignored."));
    }
    private int mute(CommandSourceStack source,String name,String time)throws CommandSyntaxException{
        return mute(source,name,time,"off".equals(time)?"Mute removed":"Muted");
    }
    private int mute(CommandSourceStack source,String name,String time,String reason)throws CommandSyntaxException{
        require(source,"mute");var profile=profile(source.getServer(),name);var online=source.getServer().getPlayerList().getPlayer(profile.getId());
        if(reason.isBlank()||reason.length()>256)throw error("Reason must be 1-256 characters.");
        if(!"off".equals(time)&&service.targetHas(profile.getId(),online,Permissions.PREFIX+"mute.exempt")
                .orElseThrow(()->error("Could not verify that player's protections with LuckPerms; nothing was changed. Try again.")))
            throw error("That player is protected from mute.");
        long until="off".equals(time)?0:time==null||"permanent".equals(time)?Long.MAX_VALUE:clock.getAsLong()+duration(time);
        var data=AdminData.get(source.getServer());data.player(profile.getId()).putLong("mutedUntil",until);data.setDirty();
        data.player(profile.getId()).putString("muteIssuer",source.getEntity() instanceof ServerPlayer issuer?issuer.getUUID().toString():"");
        ModerationHistory.record(source,profile.getId(),"off".equals(time)?"unmute":"mute",reason,until);
        return reply(source,profile.getName()+ ("off".equals(time)?" unmuted.":" muted."));
    }
    public static boolean muted(ServerPlayer p){return active!=null&&active.service.enabled()&&AdminData.get(p.getServer()).player(p.getUUID()).getLong("mutedUntil")>active.clock.getAsLong();}
    public static boolean ignored(ServerPlayer viewer,ServerPlayer sender){return active!=null&&active.service.enabled()&&AdminData.get(viewer.getServer()).player(viewer.getUUID()).getCompound("ignored").getLong(sender.getUUID().toString())>System.currentTimeMillis();}
    public static boolean deliverPublic(ServerPlayer viewer,ServerPlayer sender){return sender==null||!ignored(viewer,sender)&&!PlayerState.hiddenFrom(sender,viewer);}
    public void registerEvents(IEventBus bus){
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer p)expireMute(p);});
        bus.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e)->{if(service.enabled()&&e.getServer().getTickCount()%20==0)for(var p:e.getServer().getPlayerList().getPlayers())expireMute(p);});
        bus.addListener(EventPriority.HIGHEST,false,ServerChatEvent.class,e->{if(muted(e.getPlayer())){e.setCanceled(true);e.getPlayer().sendSystemMessage(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.error("You are muted."));}else if(PlayerState.vanished(e.getPlayer().getUUID())){e.setCanceled(true);e.getPlayer().sendSystemMessage(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.error("Public chat is disabled while vanished."));}});
        // Vanilla /me, /say and /teammsg broadcast without ServerChatEvent, so mutes must also stop them here
        // (including when reached through /execute ... run, which shows up as a child context).
        bus.addListener(EventPriority.HIGHEST,false,net.neoforged.neoforge.event.CommandEvent.class,e->{
            var source=e.getParseResults().getContext().getSource();
            if(!(source.getEntity() instanceof ServerPlayer player)||!muted(player))return;
            for(var context=e.getParseResults().getContext();context!=null;context=context.getChild())
                for(var node:context.getNodes()){
                    String name=node.getNode().getName();if(name.startsWith("minecraft:"))name=name.substring(10);
                    if(MUTED_CHAT_COMMANDS.contains(name)){e.setCanceled(true);source.sendFailure(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.error("You are muted."));return;}
                }
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e)->forget(e.getEntity().getUUID()));bus.addListener((ServerStoppedEvent e)->{lastMessage.clear();replyTargets.clear();});
    }
    void expireMute(ServerPlayer player){
        if(!service.enabled())return;var data=AdminData.get(player.getServer());var stored=data.player(player.getUUID());long until=stored.getLong("mutedUntil");
        if(until<=0||until==Long.MAX_VALUE||until>clock.getAsLong())return;
        String actor=stored.getString("muteIssuer");stored.putLong("mutedUntil",0);stored.remove("muteIssuer");data.setDirty();
        ModerationHistory.system(player.getServer(),player.getUUID(),"mute-expired","Timed mute expired (scheduled "+java.time.Instant.ofEpochMilli(until)+")");
        if(expiryNotices.getAsBoolean()){
            player.sendSystemMessage(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME","Your timed mute has expired."));
            try{var issuer=player.getServer().getPlayerList().getPlayer(UUID.fromString(actor));if(issuer!=null&&issuer!=player&&service.has(issuer,Permissions.PREFIX+"mute")&&!PlayerState.hiddenFrom(player,issuer))issuer.sendSystemMessage(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME","Timed mute expired for "+player.getGameProfile().getName()+"."));}catch(IllegalArgumentException ignored){}
        }
    }
    void forget(UUID player){lastMessage.remove(player);replyTargets.remove(player);replyTargets.values().removeIf(player::equals);}
}
