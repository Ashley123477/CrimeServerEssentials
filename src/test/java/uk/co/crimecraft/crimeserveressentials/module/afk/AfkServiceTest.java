package uk.co.crimecraft.crimeserveressentials.module.afk;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AfkServiceTest {
    private final AtomicLong now = new AtomicLong();
    private final UUID id = UUID.randomUUID();
    private MinecraftServer server;
    private ServerPlayer player;
    private PermissionService permissions;
    private AfkService module;
    @BeforeEach void setup() {
        server = mock(MinecraftServer.class, RETURNS_DEEP_STUBS);
        player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(id);
        when(player.getGameProfile()).thenReturn(new GameProfile(id, "IdlePlayer"));
        player.connection = mock(ServerGamePacketListenerImpl.class);
        when(server.getPlayerList().getPlayers()).thenReturn(List.of(player));
        when(server.getPlayerIdleTimeout()).thenReturn(0);
        permissions = mock(PermissionService.class);
        when(permissions.decision(id, Permissions.AFK_EXEMPT)).thenReturn(Optional.of(false));
        module = new AfkService(permissions, now::get);
        module.applySettings(new AfkSettings(true, 1, 10, "Warning {remaining_seconds}", "Idle {player} {idle_minutes}"));
        module.tick(server);
    }
    private void advance(int seconds) { now.addAndGet(TimeUnit.SECONDS.toNanos(seconds)); module.tick(server); }
    @Test void sendsOneWarningAndDisconnectsWithConfiguredMessage() {
        advance(50); module.tick(server);
        verify(player, times(1)).sendSystemMessage(argThat(message -> message.getString().equals("CRIME » Warning 10")));
        advance(10);
        verify(player.connection).disconnect(argThat((Component message) -> message.getString().equals("CRIME » Idle IdlePlayer 1")));
        verify(server, never()).setPlayerIdleTimeout(anyInt());
    }
    @Test void exemptionAndUnavailableProviderPreventDisconnect() {
        when(permissions.decision(id, Permissions.AFK_EXEMPT)).thenReturn(Optional.of(true));
        advance(600); verifyNoInteractions(player.connection);
        when(permissions.decision(id, Permissions.AFK_EXEMPT)).thenReturn(Optional.empty());
        advance(600); verifyNoInteractions(player.connection);
        when(permissions.decision(id, Permissions.AFK_EXEMPT)).thenReturn(Optional.of(false));
        advance(1); verifyNoInteractions(player.connection);
    }
    @Test void grantBetweenEvaluationAndDisconnectPreventsKick() {
        advance(50);
        when(permissions.decision(id, Permissions.AFK_EXEMPT)).thenReturn(Optional.of(false), Optional.of(true));
        advance(10); verifyNoInteractions(player.connection);
    }
    @Test void reloadClearsWarningsAndGivesFullTimeout() {
        advance(50);
        module.applySettings(new AfkSettings(true, 1, 0, "", "kick"));
        advance(59); verifyNoInteractions(player.connection);
        advance(1); verify(player.connection).disconnect(any(Component.class));
    }
    @Test void essentialsModuleSwitchDisablesAfkAndReenableGetsGrace() {
        var enabled = new java.util.concurrent.atomic.AtomicBoolean(true);
        module = new AfkService(permissions, now::get, enabled::get);
        module.applySettings(new AfkSettings(true, 1, 0, "", "kick"));
        module.tick(server);
        enabled.set(false); advance(600);
        verifyNoInteractions(player.connection);
        enabled.set(true); module.tick(server); advance(59);
        verifyNoInteractions(player.connection);
        advance(1); verify(player.connection).disconnect(any(Component.class));
    }
    @Test void vanillaTimeoutDoesNotGetRewritten() {
        when(server.getPlayerIdleTimeout()).thenReturn(5);
        module.tick(server);
        module.tick(server);
        verify(server, never()).setPlayerIdleTimeout(anyInt());
    }
    private void moveHook(ServerboundMovePlayerPacket packet) throws Exception {
        var level = mock(ServerLevel.class);
        when(level.getServer()).thenReturn(server);
        when(player.serverLevel()).thenReturn(level);
        when(player.getServer()).thenReturn(server);
        when(server.isSameThread()).thenReturn(true);
        when(server.getPlayerList().getPlayer(id)).thenReturn(player);
        doAnswer(call -> { ((Runnable)call.getArgument(0)).run(); return null; }).when(server).execute(any(Runnable.class));
        player.connection.player = player;
        var method = java.util.Arrays.stream(ServerGamePacketListenerImpl.class.getDeclaredMethods())
                .filter(candidate -> candidate.getName().contains("crimeserveressentials$move")).findFirst().orElseThrow();
        method.setAccessible(true);
        method.invoke(player.connection, packet, new CallbackInfo("handleMovePlayer", false));
    }
    @Test void transformedMovementHookResetsActivityForWalkingAndLooking() throws Exception {
        when(player.getDeltaMovement()).thenReturn(Vec3.ZERO);
        advance(49);
        moveHook(new ServerboundMovePlayerPacket.Pos(.1, 0, 0, true));
        advance(49); verifyNoInteractions(player.connection);
        moveHook(new ServerboundMovePlayerPacket.Rot(15, 0, true));
        advance(49); verifyNoInteractions(player.connection);
        verify(player, never()).sendSystemMessage(any(Component.class));
    }
    @Test void transformedMovementHookIgnoresPassengerMotionAndPendingTeleport() throws Exception {
        when(player.getDeltaMovement()).thenReturn(Vec3.ZERO);
        when(player.isPassenger()).thenReturn(true);
        advance(49);
        moveHook(new ServerboundMovePlayerPacket.Pos(3, 0, 0, true));
        advance(1); verify(player).sendSystemMessage(any(Component.class));
        var field = ServerGamePacketListenerImpl.class.getDeclaredField("awaitingPositionFromClient");
        field.setAccessible(true); field.set(player.connection, new Vec3(3, 0, 0));
        moveHook(new ServerboundMovePlayerPacket.Rot(15, 0, true));
        advance(10); verify(player.connection).disconnect(any(Component.class));
    }
}
