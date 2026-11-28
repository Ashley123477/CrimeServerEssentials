package uk.co.crimecraft.crimeserveressentials.module.disclaimer;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import uk.co.crimecraft.crimeserveressentials.module.utility.AdminData;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DisclaimerModuleTest {
    private AdminData data;private ServerPlayer player;private MinecraftServer server;private ServerLevel world;
    private PermissionService permissions;private DisclaimerModule module;private CommandSourceStack source;
    private final AtomicLong now=new AtomicLong();
    private final DisclaimerSettings settings=new DisclaimerSettings(1,"Disclaimer","Read this text.","");
    @BeforeAll static void bootstrap(){SharedConstants.tryDetectVersion();Bootstrap.bootStrap();}
    @BeforeEach void setup()throws Exception{
        data=new AdminData();server=mock(MinecraftServer.class);world=mock(ServerLevel.class);var storage=mock(DimensionDataStorage.class);var players=mock(PlayerList.class);
        when(server.overworld()).thenReturn(world);when(world.getDataStorage()).thenReturn(storage);when(world.dimension()).thenReturn(Level.OVERWORLD);when(storage.computeIfAbsent(any(),eq("crimeserveressentials_admin"))).thenReturn(data);
        when(server.getPlayerList()).thenReturn(players);when(server.isSameThread()).thenReturn(true);
        player=mock(ServerPlayer.class);UUID id=UUID.randomUUID();when(player.getUUID()).thenReturn(id);when(player.getServer()).thenReturn(server);when(player.level()).thenReturn(world);when(player.position()).thenReturn(new Vec3(2,64,2));
        when(player.getGameProfile()).thenReturn(new com.mojang.authlib.GameProfile(id,"Player"));when(players.getPlayer(id)).thenReturn(player);when(players.getPlayerByName("Player")).thenReturn(player);when(players.getPlayers()).thenReturn(List.of(player));
        player.connection=mock(ServerGamePacketListenerImpl.class);player.connection.player=player;
        permissions=mock(PermissionService.class);source=mock(CommandSourceStack.class);when(source.getEntity()).thenReturn(player);when(source.getPlayerOrException()).thenReturn(player);when(source.getServer()).thenReturn(server);
        now.set(0);module=new DisclaimerModule(permissions,()->true,now::get,settings);
    }
    private UUID token(){
        var captured=ArgumentCaptor.forClass(Component.class);verify(player,atLeastOnce()).sendSystemMessage(captured.capture());
        return captured.getAllValues().stream().map(c->c.getStyle().getClickEvent()).filter(Objects::nonNull).filter(c->c.getValue().startsWith("/disclaimer accept "))
                .map(c->UUID.fromString(c.getValue().split(" ")[2])).reduce((a,b)->b).orElseThrow();
    }
    private boolean respond(UUID token,boolean read,boolean age,boolean decline){return module.respond(player,new DisclaimerPayload.Acknowledge(token,read,age,decline));}
    @Test void mandatoryNoticeRequiresBothConfirmationsAndPersistsWithoutPlayerPermission()throws Exception{
        assertTrue(module.needsNotice(player));module.joining(player);assertTrue(DisclaimerModule.blocked(player));module.open(player);UUID token=token();
        assertFalse(respond(UUID.randomUUID(),true,true,false));assertFalse(respond(token,false,true,false));assertFalse(respond(token,true,false,false));assertTrue(DisclaimerModule.blocked(player));
        assertTrue(respond(token,true,true,false));assertFalse(DisclaimerModule.blocked(player));assertFalse(module.needsNotice(player));assertFalse(respond(token,true,true,false));
        var loaded=AdminData.load(data.save(new net.minecraft.nbt.CompoundTag(),null),null);assertEquals(settings.fingerprint(),loaded.player(player.getUUID()).getString("disclaimerAccepted"));assertTrue(loaded.player(player.getUUID()).getBoolean("disclaimerAgeOrConsent"));
    }
    @Test void decliningDisconnectsAndDoesNotCreateAcceptance(){
        module.joining(player);module.open(player);assertTrue(respond(token(),false,false,true));verify(player.connection).disconnect(any(Component.class));
        assertEquals("",data.player(player.getUUID()).getString("disclaimerAccepted"));module.forget(player.getUUID());assertTrue(module.needsNotice(player));
    }
    @Test void changedTextOrRevisionRequiresFreshNoticeAndExemptionIsExplicit(){
        module.joining(player);module.open(player);assertTrue(respond(token(),true,true,false));
        module=new DisclaimerModule(permissions,()->true,now::get,new DisclaimerSettings(1,"Disclaimer","Changed text.",""));assertTrue(module.needsNotice(player));
        when(permissions.has(player,Permissions.PREFIX+"disclaimer.bypass")).thenReturn(true);assertFalse(module.needsNotice(player));
    }
    @Test void closingReopeningLogoutAndResetInvalidateTokens()throws Exception{
        module.joining(player);module.open(player);UUID old=token();module.open(player);assertEquals(old,token());
        now.set(1_000_000_001L);module.open(player);UUID fresh=token();assertNotEquals(old,fresh);assertFalse(respond(old,true,true,false));
        module.forget(player.getUUID());assertFalse(respond(fresh,true,true,false));module.joining(player);now.addAndGet(1_000_000_001L);module.open(player);fresh=token();
        when(permissions.has(source,Permissions.PREFIX+"disclaimer.reset")).thenReturn(true);module.reset(source,"Player");assertFalse(respond(fresh,true,true,false));assertTrue(DisclaimerModule.blocked(player));
    }
    @Test void chatClientAcknowledgementCommandRequiresExplicitBothStatements()throws Exception{
        module.joining(player);module.open(player);UUID token=token();var dispatcher=new CommandDispatcher<CommandSourceStack>();module.register(dispatcher);
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("disclaimer accept "+token,source));assertTrue(DisclaimerModule.blocked(player));
        dispatcher.execute("disclaimer accept "+token+" age-confirmed acknowledged",source);assertFalse(DisclaimerModule.blocked(player));
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("disclaimer",source));
    }
    @Test void transformedInteractionHandlerRejectsPacketsUntilAcceptance()throws Exception{
        module.joining(player);module.open(player);UUID token=token();
        var handler=Arrays.stream(ServerGamePacketListenerImpl.class.getDeclaredMethods()).filter(m->m.getName().contains("cse$freeze")).findFirst().orElseThrow();handler.setAccessible(true);
        var before=new CallbackInfo("disclaimer",true);handler.invoke(player.connection,before);assertTrue(before.isCancelled());
        respond(token,true,true,false);var after=new CallbackInfo("disclaimer",true);handler.invoke(player.connection,after);assertFalse(after.isCancelled());
    }
    @Test void expiredNoticeCannotWriteAcceptance(){
        module.joining(player);module.open(player);UUID token=token();now.set(600_000_000_001L);assertFalse(respond(token,true,true,false));assertTrue(DisclaimerModule.blocked(player));
    }
    @Test void pendingCommandsAreBlockedAndLogoutProtectionLastsThroughOtherListeners(){
        var bus=net.neoforged.bus.api.BusBuilder.builder().build();module.registerEvents(bus);module.joining(player);
        var dispatcher=new CommandDispatcher<CommandSourceStack>();module.register(dispatcher);dispatcher.register(net.minecraft.commands.Commands.literal("other").executes(c->1));
        var denied=new net.neoforged.neoforge.event.CommandEvent(dispatcher.parse("other",source));bus.post(denied);assertTrue(denied.isCanceled());
        var allowed=new net.neoforged.neoforge.event.CommandEvent(dispatcher.parse("disclaimer",source));bus.post(allowed);assertFalse(allowed.isCanceled());
        bus.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event)->assertTrue(DisclaimerModule.blocked(player)));
        bus.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(player));assertFalse(DisclaimerModule.blocked(player));
    }
}
