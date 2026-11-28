package uk.co.crimecraft.crimeserveressentials.module.afk;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ManualAfkServiceTest {
    private final AtomicLong clock = new AtomicLong();
    private final AtomicBoolean grant = new AtomicBoolean(true), enabled = new AtomicBoolean(true);
    private ManualAfkService service;
    private ServerPlayer player;
    private PlayerList players;
    private CommandSourceStack source;
    private CommandDispatcher<CommandSourceStack> dispatcher;
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void setup() throws Exception {
        player = mock(ServerPlayer.class); source = mock(CommandSourceStack.class);
        UUID uuid = UUID.randomUUID();
        when(player.getUUID()).thenReturn(uuid);
        when(player.getGameProfile()).thenReturn(new GameProfile(uuid, "Tester"));
        when(source.getPlayerOrException()).thenReturn(player);
        var server = mock(MinecraftServer.class); players = mock(PlayerList.class);
        when(player.getServer()).thenReturn(server); when(server.getPlayerList()).thenReturn(players);
        var permissions = mock(PermissionService.class);
        when(permissions.has(source, Permissions.AFK)).thenAnswer(call -> grant.get());
        when(permissions.has(player, Permissions.AFK)).thenAnswer(call -> grant.get());
        service = new ManualAfkService(permissions, enabled::get, clock::get);
        dispatcher = new CommandDispatcher<>(); service.registerCommands(dispatcher);
    }
    @Test void toggleActivityAndCooldownBoundPublicChat() throws Exception {
        assertEquals(1, dispatcher.execute("afk", source)); assertTrue(service.isAway(player));
        assertTrue(ManualAfkService.away(player));
        ManualAfkService.activity(player); assertFalse(service.isAway(player));
        assertFalse(ManualAfkService.away(player));
        assertEquals(0, dispatcher.execute("afk", source));
        verify(players, times(1)).broadcastSystemMessage(any(), eq(false));
        clock.set(ManualAfkState.COOLDOWN);
        dispatcher.execute("afk", source); assertTrue(service.isAway(player));
        clock.set(ManualAfkState.COOLDOWN * 2);
        dispatcher.execute("afk", source); assertFalse(service.isAway(player));
        verify(players, times(3)).broadcastSystemMessage(any(), eq(false));
    }
    @Test void permissionRevocationAndDisablingPreventParsedToggle() {
        var parsed = dispatcher.parse("afk", source);
        grant.set(false); assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        grant.set(true); enabled.set(false); assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        verifyNoInteractions(players);
    }
    @Test void revocationClearsStatusWithoutResettingSpamBudget() throws Exception {
        dispatcher.execute("afk", source);
        grant.set(false);
        when(players.getPlayers()).thenReturn(java.util.List.of(player));
        service.tick(player.getServer());
        assertFalse(service.isAway(player));
        grant.set(true);
        assertFalse(service.isAway(player));
        assertEquals(0, dispatcher.execute("afk", source));
        verify(players, times(1)).broadcastSystemMessage(any(), eq(false));
    }
    @Test void commandPermissionAloneAllowsToggleAndKeepsStatusUntilRevoked() throws Exception {
        var api = mock(net.luckperms.api.LuckPerms.class, RETURNS_DEEP_STUBS);
        var user = mock(net.luckperms.api.model.user.User.class, RETURNS_DEEP_STUBS);
        var options = mock(net.luckperms.api.query.QueryOptions.class);
        var data = mock(net.luckperms.api.cacheddata.CachedPermissionData.class);
        when(api.getUserManager().getUser(player.getUUID())).thenReturn(user);
        when(api.getContextManager().getQueryOptions(user)).thenReturn(java.util.Optional.of(options));
        when(user.getCachedData().getPermissionData(options)).thenReturn(data);
        when(data.checkPermission(anyString())).thenReturn(net.luckperms.api.util.Tristate.UNDEFINED);
        var rootGranted = new AtomicBoolean(true);
        when(data.checkPermission(Permissions.PREFIX + "command.afk")).thenAnswer(call -> rootGranted.get()
                ? net.luckperms.api.util.Tristate.TRUE : net.luckperms.api.util.Tristate.UNDEFINED);
        when(source.getEntity()).thenReturn(player);
        when(players.getPlayers()).thenReturn(java.util.List.of(player));
        var permissions = new PermissionService(() -> api);

        for (var legacyPermission : java.util.List.of(net.luckperms.api.util.Tristate.UNDEFINED,
                net.luckperms.api.util.Tristate.FALSE)) {
            rootGranted.set(true);
            when(data.checkPermission(Permissions.AFK)).thenReturn(legacyPermission);
            service = new ManualAfkService(permissions, enabled::get, clock::get);
            dispatcher = new CommandDispatcher<>();
            service.registerCommands(dispatcher);
            assertEquals(1, dispatcher.execute("afk", source));
            service.tick(player.getServer());
            assertTrue(service.isAway(player));
            assertFalse(permissions.has(player, Permissions.AFK_EXEMPT));

            rootGranted.set(false);
            service.tick(player.getServer());
            assertFalse(service.isAway(player));
            assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("afk", source));
            rootGranted.set(true);
            assertFalse(service.isAway(player));
        }
    }
    @Test void separateCommandActivityHookIsApplied() {
        assertTrue(java.util.Arrays.stream(net.minecraft.server.network.ServerGamePacketListenerImpl.class.getDeclaredMethods())
                .anyMatch(method -> method.getName().contains("crimeserveressentials$chatCommand")));
    }
}
