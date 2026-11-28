package uk.co.crimecraft.crimeserveressentials.module.utility;
import java.util.*;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.server.players.PlayerList;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.junit.jupiter.api.*;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlayerStateTest {
    private ServerPlayer player,viewer;private MinecraftServer server;private PlayerState state;private PermissionService permissions;private CommandSourceStack source;private AdminData data;private final Set<String> grants=new HashSet<>();
    @BeforeAll static void bootstrap(){SharedConstants.tryDetectVersion();Bootstrap.bootStrap();}
    @BeforeEach void setup()throws Exception{
        for(String name:List.of("HIDDEN","SEE")){var field=PlayerState.class.getDeclaredField(name);field.setAccessible(true);((Set<?>)field.get(null)).clear();}
        grants.clear();permissions=mock(PermissionService.class);server=mock(MinecraftServer.class);var players=mock(PlayerList.class);var world=mock(ServerLevel.class);var storage=mock(DimensionDataStorage.class);
        data=new AdminData();when(server.overworld()).thenReturn(world);when(world.getDataStorage()).thenReturn(storage);when(storage.computeIfAbsent(any(),eq("crimeserveressentials_admin"))).thenReturn(data);
        player=player("Hidden",world);viewer=player("Viewer",world);source=mock(CommandSourceStack.class);when(source.getServer()).thenReturn(server);when(source.getPlayerOrException()).thenReturn(player);when(source.getEntity()).thenReturn(player);
        when(source.getTextName()).thenReturn("Hidden");when(server.getPlayerList()).thenReturn(players);when(players.getPlayer(player.getUUID())).thenReturn(player);when(players.getPlayers()).thenReturn(List.of(player,viewer));when(world.dimension()).thenReturn(net.minecraft.world.level.Level.OVERWORLD);
        when(permissions.has(eq(source),anyString())).thenAnswer(c->grants.contains(c.getArgument(1)));when(permissions.has(eq(player),anyString())).thenAnswer(c->grants.contains(c.getArgument(1)));state=new PlayerState(permissions,()->true);
    }
    private ServerPlayer player(String name,ServerLevel level)throws Exception{var p=mock(ServerPlayer.class);UUID id=UUID.randomUUID();when(p.getUUID()).thenReturn(id);when(p.getGameProfile()).thenReturn(new com.mojang.authlib.GameProfile(id,name));when(p.getServer()).thenReturn(server);when(p.level()).thenReturn(level);when(p.position()).thenReturn(Vec3.ZERO);p.connection=mock(ServerGamePacketListenerImpl.class);var field=ServerPlayer.class.getDeclaredField("gameMode");field.setAccessible(true);field.set(p,mock(ServerPlayerGameMode.class));when(p.gameMode.getGameModeForPlayer()).thenReturn(net.minecraft.world.level.GameType.SURVIVAL);return p;}
    @Test void vanishedEntryIsRemovedFromRecipientPacketWithoutMutatingSharedPacket()throws Exception{
        grants.add(Permissions.PREFIX+"vanish");data.flag(player.getUUID(),"vanished",true);PlayerState.joining(player);
        var packet=ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(player,viewer));viewer.connection.player=viewer;
        var handler=Arrays.stream(ServerCommonPacketListenerImpl.class.getDeclaredMethods()).filter(m->m.getName().contains("cse$filter")&&m.getParameterCount()==1).findFirst().orElseThrow();handler.setAccessible(true);
        var filtered=(ClientboundPlayerInfoUpdatePacket)handler.invoke(viewer.connection,packet);
        assertEquals(2,packet.entries().size());assertEquals(1,filtered.entries().size());assertEquals(viewer.getUUID(),filtered.entries().getFirst().profileId());assertEquals(packet.actions(),filtered.actions());
        assertFalse(PlayerState.hidden(player.getUUID(),player.getUUID()));
    }
    @Test void godAndFreezeRecheckInitiatingPermissions()throws Exception{
        var bus=BusBuilder.builder().build();state.registerEvents(bus);
        assertThrows(CommandSyntaxException.class,()->state.toggle(source,"god",null));grants.add(Permissions.PREFIX+"god");state.toggle(source,"god",null);
        var damage=new LivingIncomingDamageEvent(player,new DamageContainer(mock(net.minecraft.world.damagesource.DamageSource.class),5));bus.post(damage);assertTrue(damage.isCanceled());
        grants.remove(Permissions.PREFIX+"god");var revoked=new LivingIncomingDamageEvent(player,new DamageContainer(mock(net.minecraft.world.damagesource.DamageSource.class),5));bus.post(revoked);assertFalse(revoked.isCanceled());
        grants.add(Permissions.PREFIX+"freeze");state.toggle(source,"freeze",null);assertTrue(PlayerState.frozen(player));
        grants.remove(Permissions.PREFIX+"freeze");bus.post(new ServerTickEvent.Post(()->true,server));assertFalse(PlayerState.frozen(player));
    }
    @Test void durationFirstFreezeExpiresAndReplacementTimerDoesNotEndEarly()throws Exception{
        var now=new java.util.concurrent.atomic.AtomicLong(1000000);state=new PlayerState(permissions,()->true,now::get,()->true);var bus=BusBuilder.builder().build();state.registerEvents(bus);
        var players=server.getPlayerList();when(players.getPlayerByName("Viewer")).thenReturn(viewer);when(players.getPlayer(viewer.getUUID())).thenReturn(viewer);
        grants.add(Permissions.PREFIX+"freeze");grants.add(Permissions.PREFIX+"freeze.others");var dispatcher=new com.mojang.brigadier.CommandDispatcher<CommandSourceStack>();state.register(dispatcher);
        dispatcher.execute("freeze 5m Viewer Testing",source);assertTrue(PlayerState.frozen(viewer));
        now.addAndGet(299999);bus.post(new ServerTickEvent.Post(()->true,server));assertTrue(PlayerState.frozen(viewer));
        dispatcher.execute("freeze 10m Viewer Extended",source);now.incrementAndGet();bus.post(new ServerTickEvent.Post(()->true,server));assertTrue(PlayerState.frozen(viewer));
        now.addAndGet(600000);bus.post(new ServerTickEvent.Post(()->true,server));assertFalse(PlayerState.frozen(viewer));bus.post(new ServerTickEvent.Post(()->true,server));
        var history=ModerationHistory.entries(data,viewer.getUUID());assertEquals(3,history.size());assertEquals("freeze-expired",history.getCompound(2).getString("action"));verify(viewer,times(3)).sendSystemMessage(any(net.minecraft.network.chat.Component.class));
    }
    @Test void timedFreezeAndUnfreezeRecheckStaffPermissions()throws Exception{
        state=new PlayerState(permissions,()->true,()->1000000,()->true);var players=server.getPlayerList();when(players.getPlayerByName("Viewer")).thenReturn(viewer);
        grants.add(Permissions.PREFIX+"freeze");assertThrows(CommandSyntaxException.class,()->state.timedFreeze(source,"Viewer","5m","Test"));
        grants.add(Permissions.PREFIX+"freeze.others");state.timedFreeze(source,"Viewer","5m","Test");assertTrue(PlayerState.frozen(viewer));grants.remove(Permissions.PREFIX+"freeze.others");assertThrows(CommandSyntaxException.class,()->state.unfreeze(source,"Viewer"));
        grants.add(Permissions.PREFIX+"freeze.others");state.unfreeze(source,"Viewer");assertFalse(PlayerState.frozen(viewer));
    }
}
