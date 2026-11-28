package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.*;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import static uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.*;

public final class PlayerState {
    private static final Set<UUID> HIDDEN = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> SEE = ConcurrentHashMap.newKeySet();
    private static PlayerState active;
    private final PermissionService permissions; private final BooleanSupplier enabled;
    private final Map<UUID,UUID> gods=new HashMap<>();
    private final java.util.function.LongSupplier clock;
    private final BooleanSupplier expiryNotices;
    private record Frozen(UUID actor, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension,Vec3 position,long until){}
    private final Map<UUID,Frozen> frozen=new HashMap<>();
    public PlayerState(PermissionService permissions,BooleanSupplier enabled){this(permissions,enabled,System::currentTimeMillis,()->uk.co.crimecraft.crimeserveressentials.EssentialsConfig.RESTRICTION_EXPIRY_NOTICES.get());}
    PlayerState(PermissionService permissions,BooleanSupplier enabled,java.util.function.LongSupplier clock,BooleanSupplier expiryNotices){this.permissions=permissions;this.enabled=enabled;this.clock=clock;this.expiryNotices=expiryNotices;active=this;}
    public static boolean hidden(UUID target,UUID viewer){return HIDDEN.contains(target)&&!target.equals(viewer)&&!SEE.contains(viewer);}
    public static boolean vanished(UUID id){return HIDDEN.contains(id);}
    public static void joining(ServerPlayer p){
        if(active==null)return;if(!active.enabled.getAsBoolean()){HIDDEN.remove(p.getUUID());SEE.remove(p.getUUID());return;}
        if(active.permissions.has(p,Permissions.PREFIX+"vanish.see"))SEE.add(p.getUUID());else SEE.remove(p.getUUID());
        if(AdminData.get(p.getServer()).flag(p.getUUID(),"vanished")&&active.permissions.has(p,Permissions.PREFIX+"vanish"))HIDDEN.add(p.getUUID());else HIDDEN.remove(p.getUUID());
    }
    public static boolean hiddenFrom(ServerPlayer target,Entity viewer){return hidden(target.getUUID(),viewer==null?new UUID(0,0):viewer.getUUID());}
    public static boolean frozen(ServerPlayer player){return active!=null&&active.enabled.getAsBoolean()&&active.frozen.containsKey(player.getUUID());}
    public static long freezeUntil(ServerPlayer player){var value=active==null?null:active.frozen.get(player.getUUID());return value==null?0:value.until();}
    private boolean has(CommandSourceStack source,String name){return enabled.getAsBoolean()&&permissions.has(source,Permissions.PREFIX+name);}
    public void register(CommandDispatcher<CommandSourceStack> dispatcher){
        for(String name:List.of("god","freeze","vanish")) dispatcher.register(Commands.literal(name).requires(s->has(s,name))
                .executes(c->toggle(c.getSource(),name,null))
                .then(Commands.argument("player",StringArgumentType.word()).executes(c->toggle(c.getSource(),name,StringArgumentType.getString(c,"player")))
                        .then(Commands.argument("duration",StringArgumentType.word()).requires(s->name.equals("freeze"))
                                .executes(c->timedFreezeArguments(c.getSource(),StringArgumentType.getString(c,"player"),StringArgumentType.getString(c,"duration"),"Timed freeze"))
                                .then(Commands.argument("reason",StringArgumentType.greedyString()).executes(c->timedFreezeArguments(c.getSource(),StringArgumentType.getString(c,"player"),StringArgumentType.getString(c,"duration"),StringArgumentType.getString(c,"reason")))))));
        dispatcher.register(Commands.literal("unfreeze").requires(s->has(s,"freeze")).executes(c->unfreeze(c.getSource(),null))
                .then(Commands.argument("player",StringArgumentType.word()).executes(c->unfreeze(c.getSource(),StringArgumentType.getString(c,"player")))));
    }
    private int timedFreezeArguments(CommandSourceStack source,String first,String second,String reason)throws CommandSyntaxException{
        return first.matches("[1-9][0-9]{0,6}[smhd]")?timedFreeze(source,second,first,reason):timedFreeze(source,first,second,reason);
    }
    int timedFreeze(CommandSourceStack source,String who,String time,String reason)throws CommandSyntaxException{
        if(!has(source,"freeze"))throw error("You do not have permission to do that.");
        var player=online(source.getServer(),who);if(source.getEntity()!=player&&!has(source,"freeze.others"))throw error("Missing freeze.others permission.");
        if(source.getEntity()!=player&&permissions.has(player,Permissions.PREFIX+"freeze.exempt"))throw error("That player is protected from freeze.");
        if(reason.isBlank()||reason.length()>256)throw error("Reason must be 1-256 characters.");
        long until=clock.getAsLong()+duration(time);
        player.stopRiding();player.closeContainer();frozen.put(player.getUUID(),new Frozen(source.getEntity()==null?null:source.getEntity().getUUID(),player.level().dimension(),player.position(),until));
        ModerationHistory.record(source,player.getUUID(),"freeze",reason,until);player.sendSystemMessage(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME","You are frozen until "+java.time.Instant.ofEpochMilli(until)+": "+reason));
        return reply(source,"Frozen "+player.getGameProfile().getName()+" until "+java.time.Instant.ofEpochMilli(until)+".");
    }
    int unfreeze(CommandSourceStack source,String who)throws CommandSyntaxException{
        if(!has(source,"freeze"))throw error("You do not have permission to do that.");var player=who==null?source.getPlayerOrException():online(source.getServer(),who);
        if(source.getEntity()!=player&&!has(source,"freeze.others"))throw error("Missing freeze.others permission.");
        if(frozen.remove(player.getUUID())==null)throw error("Player is not frozen.");ModerationHistory.record(source,player.getUUID(),"unfreeze","Released by staff",0);
        player.sendSystemMessage(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME","You are no longer frozen."));return reply(source,"Unfroze "+player.getGameProfile().getName()+".");
    }
    int toggle(CommandSourceStack source,String name,String who)throws CommandSyntaxException{
        if(!has(source,name))throw error("You do not have permission to do that.");
        var player=who==null?source.getPlayerOrException():online(source.getServer(),who);
        if(source.getEntity()!=player&&!has(source,name+".others"))throw error("Missing "+name+".others permission.");
        if(name.equals("freeze")&&source.getEntity()!=player&&permissions.has(player,Permissions.PREFIX+"freeze.exempt"))throw error("That player is protected from freeze.");
        boolean value;
        UUID actor=source.getEntity()==null?null:source.getEntity().getUUID();
        if(name.equals("god")){value=!gods.containsKey(player.getUUID());if(value)gods.put(player.getUUID(),actor);else gods.remove(player.getUUID());}
        else if(name.equals("freeze")){value=frozen.remove(player.getUUID())==null;if(value){player.stopRiding();player.closeContainer();frozen.put(player.getUUID(),new Frozen(actor,player.level().dimension(),player.position(),Long.MAX_VALUE));}ModerationHistory.record(source,player.getUUID(),value?"freeze":"unfreeze",value?"Frozen by staff":"Released by staff",value?Long.MAX_VALUE:0);}
        else {value=!HIDDEN.contains(player.getUUID());if(value)player.stopRiding();AdminData.get(player.getServer()).flag(player.getUUID(),"vanished",value);AdminData.get(player.getServer()).setDirty();player.getServer().overworld().getDataStorage().save();visibility(player,value);}
        String feature=switch(name){case "god"->"God mode";case "freeze"->"Freeze";default->"Vanish";};
        uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.send(source,
            uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.state(feature,player.getGameProfile().getName(),value));
        return 1;
    }
    private void visibility(ServerPlayer player,boolean hidden){
        if(hidden)HIDDEN.add(player.getUUID());else HIDDEN.remove(player.getUUID());
        player.getServer().invalidateStatus();
        // Remove existing pairings, then rebuild with the tracking mixin's visibility checks.
        player.serverLevel().getChunkSource().removeEntity(player);
        for(var viewer:player.getServer().getPlayerList().getPlayers()){
            if(hidden(player.getUUID(),viewer.getUUID())){JourneyMapIntegration.remove(viewer,player.getUUID());viewer.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(player.getUUID())));}
            else viewer.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(player)));
        }
        player.serverLevel().getChunkSource().addEntity(player);
    }
    public void registerEvents(IEventBus bus){
        bus.addListener((ServerAboutToStartEvent e)->{HIDDEN.clear();SEE.clear();gods.clear();frozen.clear();JourneyMapIntegration.start();});
        bus.addListener(EventPriority.HIGHEST,false,LivingIncomingDamageEvent.class,e->{if(e.getEntity() instanceof ServerPlayer p&&enabled.getAsBoolean()&&!e.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)&&(vanished(p.getUUID())||gods.containsKey(p.getUUID())&&authorized(p,gods.get(p.getUUID()),"god")))e.setCanceled(true);});
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer p){
            if(permissions.has(p,Permissions.PREFIX+"vanish.see"))SEE.add(p.getUUID());
            if(enabled.getAsBoolean()&&AdminData.get(p.getServer()).flag(p.getUUID(),"vanished")&&permissions.has(p,Permissions.PREFIX+"vanish"))visibility(p,true);
            // Refresh the joining viewer's full list after all modules have applied their state.
            for(var other:p.getServer().getPlayerList().getPlayers())if(hiddenFrom(other,p)){JourneyMapIntegration.remove(p,other.getUUID());p.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(other.getUUID())));}
        }});
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{gods.remove(e.getEntity().getUUID());frozen.remove(e.getEntity().getUUID());SEE.remove(e.getEntity().getUUID());});
        bus.addListener((ServerTickEvent.Post e)->{
            for(var p:e.getServer().getPlayerList().getPlayers()){
                var state=frozen.get(p.getUUID());if(state!=null){
                    if(state.until!=Long.MAX_VALUE&&clock.getAsLong()>=state.until){
                        frozen.remove(p.getUUID());ModerationHistory.system(e.getServer(),p.getUUID(),"freeze-expired","Timed freeze expired");
                        if(expiryNotices.getAsBoolean()){
                            p.sendSystemMessage(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME","Your timed freeze has expired."));var issuer=state.actor==null?null:e.getServer().getPlayerList().getPlayer(state.actor);
                            if(issuer!=null&&issuer!=p&&permissions.has(issuer,Permissions.PREFIX+"freeze")&&!hiddenFrom(p,issuer))issuer.sendSystemMessage(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME","Timed freeze expired for "+p.getGameProfile().getName()+"."));
                        }
                    }
                    else if(!authorized(p,state.actor,"freeze")){frozen.remove(p.getUUID());ModerationHistory.system(e.getServer(),p.getUUID(),"unfreeze","Freeze issuer left or no longer has permission");}
                    else {p.setDeltaMovement(Vec3.ZERO);var pos=state.position;
                        if(p.level().dimension()!=state.dimension){var world=e.getServer().getLevel(state.dimension);if(world!=null)p.teleportTo(world,pos.x,pos.y,pos.z,Set.of(),p.getYRot(),p.getXRot());}
                        else if(p.position().distanceToSqr(pos)>0.001)p.connection.teleport(pos.x,pos.y,pos.z,p.getYRot(),p.getXRot());}
                }
                if(e.getServer().getTickCount()%20==0){
                    if(gods.containsKey(p.getUUID())&&!authorized(p,gods.get(p.getUUID()),"god"))gods.remove(p.getUUID());
                    boolean see=enabled.getAsBoolean()&&permissions.has(p,Permissions.PREFIX+"vanish.see");boolean changed=see?SEE.add(p.getUUID()):SEE.remove(p.getUUID());
                    if(HIDDEN.contains(p.getUUID())&&(!enabled.getAsBoolean()||!permissions.has(p,Permissions.PREFIX+"vanish"))){AdminData.get(p.getServer()).flag(p.getUUID(),"vanished",false);visibility(p,false);}
                    if(changed)for(var other:e.getServer().getPlayerList().getPlayers())if(vanished(other.getUUID()))visibility(other,true);
                }
            }
            if(!enabled.getAsBoolean())frozen.clear();
        });
        bus.addListener((ServerStoppedEvent e)->{HIDDEN.clear();SEE.clear();gods.clear();frozen.clear();JourneyMapIntegration.stop();});
    }
    private boolean authorized(ServerPlayer target,UUID actor,String name){
        if(!enabled.getAsBoolean())return false;if(actor==null)return true;
        var operator=target.getServer().getPlayerList().getPlayer(actor);
        return operator!=null&&permissions.has(operator,Permissions.PREFIX+name)&&(actor.equals(target.getUUID())||permissions.has(operator,Permissions.PREFIX+name+".others"));
    }
}
