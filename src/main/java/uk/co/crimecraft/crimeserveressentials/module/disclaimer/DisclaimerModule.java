package uk.co.crimecraft.crimeserveressentials.module.disclaimer;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import net.minecraft.commands.*;
import net.minecraft.network.chat.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.module.EssentialsModule;
import uk.co.crimecraft.crimeserveressentials.module.utility.AdminData;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import static uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.*;

/** Mandatory acknowledgement is owned by the server, independently of client screen state. */
public final class DisclaimerModule implements EssentialsModule {
    private static DisclaimerModule active;
    private final PermissionService permissions;
    private final BooleanSupplier enabled;
    private final LongSupplier clock;
    private DisclaimerSettings settings;
    private final Map<UUID,Long> due=new HashMap<>(), lastOpen=new HashMap<>();
    private final Map<UUID,Session> sessions=new HashMap<>();
    private final Map<UUID,Anchor> pending=new HashMap<>();
    private record Anchor(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension,net.minecraft.world.phys.Vec3 position,float yaw,float pitch){}
    private record Session(UUID token,String fingerprint,long expires) {}
    public DisclaimerModule(PermissionService permissions){this(permissions,()->EssentialsConfig.DISCLAIMER_ENABLED.get(),System::nanoTime,null);}
    DisclaimerModule(PermissionService permissions,BooleanSupplier enabled,LongSupplier clock,DisclaimerSettings settings){
        this.permissions=permissions;this.enabled=enabled;this.clock=clock;this.settings=settings;active=this;
    }
    static DisclaimerModule active(){return active;}
    @Override public String id(){return "disclaimer";}
    @Override public boolean enabled(){return enabled.getAsBoolean();}
    private boolean has(CommandSourceStack source,String node){return enabled()&&permissions.has(source,Permissions.PREFIX+node);}
    public static boolean blocked(ServerPlayer player){return active!=null&&active.enabled()&&active.pending.containsKey(player.getUUID());}
    boolean needsNotice(ServerPlayer player){
        return enabled()&&!permissions.has(player,Permissions.PREFIX+"disclaimer.bypass")
                &&(!AdminData.get(player.getServer()).player(player.getUUID()).getString("disclaimerAccepted").equals(settings.fingerprint())
                ||!AdminData.get(player.getServer()).player(player.getUUID()).getBoolean("disclaimerAgeOrConsent"));
    }
    void joining(ServerPlayer player){
        if(!needsNotice(player))return;
        player.stopRiding();player.closeContainer();player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        pending.put(player.getUUID(),new Anchor(player.level().dimension(),player.position(),player.getYRot(),player.getXRot()));
        due.put(player.getUUID(),(long)player.getServer().getTickCount()+20);
    }
    private boolean canUse(CommandSourceStack source){return has(source,"disclaimer")||enabled()&&source.getEntity() instanceof ServerPlayer player&&blocked(player);}
    @Override public void registerCommands(RegisterCommandsEvent event){register(event.getDispatcher());}
    void register(com.mojang.brigadier.CommandDispatcher<CommandSourceStack> dispatcher){
        var root=Commands.literal("disclaimer").requires(this::canUse)
                .executes(c->{if(!canUse(c.getSource()))throw error("You do not have permission to do that.");open(c.getSource().getPlayerOrException());return 1;});
        var tokenArgument=Commands.argument("token",StringArgumentType.word()).executes(c->{throw error("Confirm both statements using /disclaimer accept <token> age-confirmed acknowledged.");});
        tokenArgument.then(Commands.literal("age-confirmed").then(Commands.literal("acknowledged").executes(c->{
                    if(!canUse(c.getSource()))throw error("You do not have permission to do that.");
                    UUID token;try{token=UUID.fromString(StringArgumentType.getString(c,"token"));}catch(IllegalArgumentException e){throw error("Use the acknowledgement link from your current disclaimer notice.");}
                    if(!respond(c.getSource().getPlayerOrException(),new DisclaimerPayload.Acknowledge(token,true,true,false)))throw error("Notice expired or no longer valid; use /disclaimer to reopen it.");return 1;
                })));
        root.then(Commands.literal("accept").then(tokenArgument));
        root.then(Commands.literal("decline").then(Commands.argument("token",StringArgumentType.word()).executes(c->{
                    if(!canUse(c.getSource()))throw error("You do not have permission to do that.");
                    UUID token;try{token=UUID.fromString(StringArgumentType.getString(c,"token"));}catch(IllegalArgumentException e){throw error("Invalid notice token.");}
                    if(!respond(c.getSource().getPlayerOrException(),new DisclaimerPayload.Acknowledge(token,false,false,true)))throw error("Notice expired; use /disclaimer to reopen it.");return 1;
                })));
        dispatcher.register(root);
        dispatcher.register(Commands.literal("disclaimerreset").requires(s->has(s,"disclaimer.reset"))
                .then(Commands.argument("player",StringArgumentType.word()).executes(c->reset(c.getSource(),StringArgumentType.getString(c,"player")))));
    }
    int reset(CommandSourceStack source,String target)throws CommandSyntaxException{
        if(!has(source,"disclaimer.reset"))throw error("You do not have permission to do that.");
        var profile=profile(source.getServer(),target);var data=AdminData.get(source.getServer());var stored=data.player(profile.getId());
        stored.remove("disclaimerAccepted");stored.remove("disclaimerAcceptedAt");stored.remove("disclaimerAgeOrConsent");data.setDirty();sessions.remove(profile.getId());
        due.put(profile.getId(),(long)source.getServer().getTickCount()+20);
        var player=source.getServer().getPlayerList().getPlayer(profile.getId());if(player!=null)joining(player);
        return reply(source,"Disclaimer acknowledgement reset for "+profile.getName()+".");
    }
    void open(ServerPlayer player){
        if(!enabled()||!blocked(player)&&!permissions.has(player,Permissions.PREFIX+"disclaimer"))return;
        long now=clock.getAsLong();Long previous=lastOpen.get(player.getUUID());if(previous!=null&&now-previous<1_000_000_000L)return;
        lastOpen.put(player.getUUID(),now);var session=new Session(UUID.randomUUID(),settings.fingerprint(),now+600_000_000_000L);sessions.put(player.getUUID(),session);
        if(player.connection.hasChannel(DisclaimerPayload.TYPE))send(player,session,true,false,"");
        else {
            player.sendSystemMessage(Component.literal(settings.title()+"\n\n"+DisclaimerSettings.displayText(settings.text())));
            if(!settings.url().isEmpty())player.sendSystemMessage(Component.literal("[Read disclaimer]").withStyle(s->s.withColor(net.minecraft.ChatFormatting.GOLD).withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL,settings.url()))));
            player.sendSystemMessage(Component.literal("You must confirm: I have read and acknowledge the disclaimer; I am 18 or older, or have consent from a parent or guardian."));
            player.sendSystemMessage(Component.literal("[I confirm both statements and accept]").withStyle(s->s.withColor(net.minecraft.ChatFormatting.GREEN).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/disclaimer accept "+session.token()+" age-confirmed acknowledged"))));
            player.sendSystemMessage(Component.literal("[Decline and leave server]").withStyle(s->s.withColor(net.minecraft.ChatFormatting.RED).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/disclaimer decline "+session.token()))));
        }
    }
    boolean respond(ServerPlayer player,DisclaimerPayload.Acknowledge response){
        var session=sessions.get(player.getUUID());
        if(session==null||!session.token().equals(response.token()))return false;
        if(response.decline()){
            sessions.remove(player.getUUID());player.connection.disconnect(Component.literal("You must acknowledge the server disclaimer and confirm you are 18 or older, or have consent from a parent or guardian, to join."));return true;
        }
        if(!enabled()||clock.getAsLong()>=session.expires()||!session.fingerprint().equals(settings.fingerprint())){
            send(player,session,false,false,"This notice is no longer valid. Use /disclaimer to reopen it.");sessions.remove(player.getUUID());return false;
        }
        if(!response.readAndAcknowledged()||!response.ageOrConsent()){
            send(player,session,false,false,"Both acknowledgement and age/parental-consent confirmation are required.");return false;
        }
        var data=AdminData.get(player.getServer());var stored=data.player(player.getUUID());stored.putString("disclaimerAccepted",session.fingerprint());stored.putLong("disclaimerAcceptedAt",System.currentTimeMillis());data.setDirty();
        stored.putBoolean("disclaimerAgeOrConsent",true);data.setDirty();
        sessions.remove(player.getUUID());pending.remove(player.getUUID());due.remove(player.getUUID());send(player,session,false,true,"Disclaimer acknowledged. Welcome to the server.");
        player.sendSystemMessage(Component.literal("We appreciate you acknowledging the disclaimer. Welcome to the server."));return true;
    }
    private void send(ServerPlayer player,Session session,boolean open,boolean accepted,String feedback){
        if(player.connection.hasChannel(DisclaimerPayload.TYPE))PacketDistributor.sendToPlayer(player,new DisclaimerPayload(session.token(),open,accepted,settings.title(),settings.text(),settings.url(),feedback));
    }
    void tick(MinecraftServer server){
        var ready=due.entrySet().stream().filter(e->e.getValue()<=server.getTickCount()).map(Map.Entry::getKey).toList();
        for(var id:ready){due.remove(id);var player=server.getPlayerList().getPlayer(id);if(player!=null&&needsNotice(player))open(player);}
        for(var id:List.copyOf(pending.keySet())){
            var player=server.getPlayerList().getPlayer(id);if(player==null)continue;
            if(!needsNotice(player)){pending.remove(id);sessions.remove(id);continue;}
            var anchor=pending.get(id);player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);player.fallDistance=0;
            if(player.level().dimension()!=anchor.dimension()){var world=server.getLevel(anchor.dimension());if(world!=null)player.teleportTo(world,anchor.position().x,anchor.position().y,anchor.position().z,Set.of(),anchor.yaw(),anchor.pitch());}
            else if(player.position().distanceToSqr(anchor.position())>0.001)player.connection.teleport(anchor.position().x,anchor.position().y,anchor.position().z,anchor.yaw(),anchor.pitch());
        }
    }
    void forget(UUID id){due.remove(id);sessions.remove(id);lastOpen.remove(id);pending.remove(id);}
    @Override public Runnable prepareReload(MinecraftServer server){
        var prepared=DisclaimerSettings.read(uk.co.crimecraft.crimeserveressentials.ConfigPaths.common());
        if(enabled())prepared.requireContent();
        return ()->{settings=prepared;sessions.clear();for(var player:server.getPlayerList().getPlayers())joining(player);};
    }
    @Override public void registerEvents(IEventBus bus){
        // Re-arm for every server start; settings are loaded even when disabled so enabling later cannot hit null settings.
        bus.addListener((ServerAboutToStartEvent e)->{active=this;settings=DisclaimerSettings.configured();if(enabled())settings.requireContent();});
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e)->{if(enabled()&&e.getEntity() instanceof ServerPlayer p)joining(p);});
        bus.addListener(EventPriority.HIGHEST,false,net.neoforged.neoforge.event.ServerChatEvent.class,e->{if(blocked(e.getPlayer()))e.setCanceled(true);});
        bus.addListener(EventPriority.HIGHEST,false,net.neoforged.neoforge.event.CommandEvent.class,e->{
            var source=e.getParseResults().getContext().getSource();
            if(source.getEntity() instanceof ServerPlayer player&&blocked(player)){
                var nodes=e.getParseResults().getContext().getNodes();
                if(nodes.isEmpty()||!nodes.getFirst().getNode().getName().equals("disclaimer")){e.setCanceled(true);source.sendFailure(Component.literal("Read and acknowledge the disclaimer before using commands."));}
            }
        });
        bus.addListener(EventPriority.HIGHEST,false,net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent.class,e->{
            if(e.getEntity() instanceof ServerPlayer player&&blocked(player)||e.getSource().getEntity() instanceof ServerPlayer attacker&&blocked(attacker))e.setCanceled(true);
        });
        bus.addListener((ServerTickEvent.Post e)->{if(enabled())tick(e.getServer());});
        // Keep pending protection through other mods' normal-priority logout penalties.
        bus.addListener(EventPriority.LOWEST,false,PlayerEvent.PlayerLoggedOutEvent.class,e->forget(e.getEntity().getUUID()));
        bus.addListener((ServerStoppedEvent e)->{due.clear();sessions.clear();lastOpen.clear();pending.clear();if(active==this)active=null;});
    }
}
