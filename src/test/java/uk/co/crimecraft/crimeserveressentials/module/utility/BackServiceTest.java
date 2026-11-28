package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.junit.jupiter.api.*;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BackServiceTest {
    private final MinecraftServer server = mock(MinecraftServer.class);
    private final ServerLevel overworld = mock(ServerLevel.class), nether = mock(ServerLevel.class);
    private final ServerPlayer player = mock(ServerPlayer.class);
    private final UUID id = UUID.randomUUID();
    private AdminData data = new AdminData();
    private final AtomicBoolean enabled = new AtomicBoolean(true);
    private final AtomicReference<Vec3> position = new AtomicReference<>(new Vec3(1.5, 64, 1.5));
    private final AtomicReference<ServerLevel> dimension = new AtomicReference<>(overworld);
    private final BackService back = new BackService(enabled::get, ignored -> data);
    private final IEventBus bus = BusBuilder.builder().build();
    private final Vec3 previous = new Vec3(10.5, 64, 10.5);

    @BeforeEach void setup() {
        when(player.getServer()).thenReturn(server);
        when(player.getUUID()).thenReturn(id);
        when(player.isAlive()).thenReturn(true);
        when(player.serverLevel()).thenAnswer(c -> dimension.get());
        when(player.position()).thenAnswer(c -> position.get());
        when(player.getBoundingBox()).thenAnswer(c -> new AABB(position.get().x - .3, position.get().y, position.get().z - .3, position.get().x + .3, position.get().y + 1.8, position.get().z + .3));
        when(overworld.dimension()).thenReturn(Level.OVERWORLD);
        when(nether.dimension()).thenReturn(Level.NETHER);
        when(server.getLevel(Level.OVERWORLD)).thenReturn(overworld);
        when(server.getLevel(Level.NETHER)).thenReturn(nether);
        for (var level : new ServerLevel[] {overworld, nether}) {
            when(level.getWorldBorder()).thenReturn(new WorldBorder());
            when(level.getMinBuildHeight()).thenReturn(-64);
            when(level.getMaxBuildHeight()).thenReturn(320);
            when(level.noCollision(eq(player), any(AABB.class))).thenReturn(true);
            when(level.getBlockState(any(BlockPos.class))).thenAnswer(c -> ((BlockPos)c.getArgument(0)).getY() < 64 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        when(player.teleportTo(any(ServerLevel.class), anyDouble(), anyDouble(), anyDouble(), anySet(), anyFloat(), anyFloat())).thenAnswer(c -> {
            dimension.set(c.getArgument(0));
            position.set(new Vec3(c.getArgument(1), c.getArgument(2), c.getArgument(3)));
            return true;
        });
        back.registerEvents(bus);
        bus.post(new ServerAboutToStartEvent(server));
    }

    @AfterEach void cleanup() { bus.post(new ServerStoppedEvent(server)); }
    private BackService.Location stored() throws Exception { return BackService.Location.read(data.player(id).getCompound("back")); }
    private void save(String world, Vec3 pos) { back.remember(player, new BackService.Location(world, pos, 90, 15)); }

    @Test void returnsAcrossDimensionsWithRotationAndSwapsLocations() throws Exception {
        var origin = position.get();
        save("minecraft:the_nether", previous);
        back.goBack(player);
        assertSame(nether, dimension.get()); assertEquals(previous, position.get());
        verify(player).teleportTo(nether, previous.x, previous.y, previous.z, Set.of(), 90, 15);
        assertEquals(origin, stored().position()); assertEquals("minecraft:overworld", stored().dimension());
        back.goBack(player);
        assertSame(overworld, dimension.get()); assertEquals(origin, position.get());
        assertEquals(previous, stored().position());
    }

    @Test void persistedHistorySurvivesSavedDataReloadAndRemainsPerPlayer() throws Exception {
        save("minecraft:overworld", previous);
        data = AdminData.load(data.save(new CompoundTag(), null), null);
        var other = UUID.randomUUID();
        assertFalse(data.player(other).contains("back"));
        back.goBack(player);
        assertEquals(previous, position.get());
    }

    @Test void failedSafetyChecksAndCancelledMovesKeepTheReturnLocation() throws Exception {
        save("minecraft:overworld", previous);
        var saved = data.player(id).getCompound("back").copy();
        when(overworld.noCollision(eq(player), any())).thenReturn(false);
        assertThrows(CommandSyntaxException.class, () -> back.goBack(player));
        assertEquals(saved, data.player(id).getCompound("back"));
        when(overworld.noCollision(eq(player), any())).thenReturn(true);
        when(player.teleportTo(any(ServerLevel.class), anyDouble(), anyDouble(), anyDouble(), anySet(), anyFloat(), anyFloat())).thenReturn(false);
        assertThrows(CommandSyntaxException.class, () -> back.goBack(player));
        assertEquals(saved, data.player(id).getCompound("back"));
        when(server.getLevel(Level.OVERWORLD)).thenReturn(null);
        assertThrows(CommandSyntaxException.class, () -> back.goBack(player));
        assertEquals(saved, data.player(id).getCompound("back"));
    }

    @Test void missingCorruptAndNonfiniteHistoryCannotTeleport() {
        assertThrows(CommandSyntaxException.class, () -> back.goBack(player));
        data.player(id).put("back", new CompoundTag());
        assertThrows(CommandSyntaxException.class, () -> back.goBack(player));
        save("minecraft:overworld", new Vec3(Double.NaN, 64, 0));
        assertThrows(CommandSyntaxException.class, () -> back.goBack(player));
        verify(player, never()).teleportTo(any(ServerLevel.class), anyDouble(), anyDouble(), anyDouble(), anySet(), anyFloat(), anyFloat());
    }

    @Test void successfulNativeTeleportCapturesTheOriginAndIgnoresNoopsFailuresAndDisabledModule() throws Exception {
        var origin = position.get();
        BackService.trackTeleport(player, () -> { position.set(previous); return true; });
        assertEquals(origin, stored().position());
        var saved = data.player(id).getCompound("back").copy();
        BackService.trackTeleport(player, () -> true);
        BackService.trackTeleport(player, () -> false);
        assertThrows(IllegalStateException.class, () -> BackService.trackTeleport(player, () -> { throw new IllegalStateException("cancelled"); }));
        assertEquals(saved, data.player(id).getCompound("back"));
        enabled.set(false);
        BackService.trackTeleport(player, () -> { position.set(Vec3.ZERO); return true; });
        BackService.rememberDeath(player);
        assertEquals(saved, data.player(id).getCompound("back"));
    }

    @Test void deathReplacesTheTeleportOriginAndSurvivesRespawn() throws Exception {
        save("minecraft:the_nether", previous);
        var death = position.get();
        BackService.rememberDeath(player);
        position.set(new Vec3(100, 64, 100));
        back.goBack(player);
        assertEquals(death, position.get());
    }

    @Test void parsedCommandsRecheckPermissionAndModuleStateAndRequireAPlayer() throws Exception {
        var source = mock(CommandSourceStack.class);
        var permissions = mock(PermissionService.class);
        var granted = new AtomicBoolean(true);
        when(permissions.has(source, Permissions.PREFIX + "back")).thenAnswer(c -> granted.get());
        doReturn(player).when(source).getPlayerOrException();
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        new TravelCommands(permissions, enabled::get, back).register(dispatcher);
        var parsed = dispatcher.parse("back", source);
        granted.set(false);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        granted.set(true); enabled.set(false);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        enabled.set(true);
        when(source.getPlayerOrException()).thenThrow(CommandSupport.error("Player required."));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        doReturn(player).when(source).getPlayerOrException();
        save("minecraft:overworld", previous);
        assertEquals(1, dispatcher.execute(parsed));
    }

    @Test void actualTransformedServerPlayerTeleportRecordsOnlyTheOutermostOrigin() throws Exception {
        var nativePlayer = mock(ServerPlayer.class, CALLS_REAL_METHODS);
        doReturn(server).when(nativePlayer).getServer(); doReturn(id).when(nativePlayer).getUUID();
        doReturn(true).when(nativePlayer).isAlive();
        doAnswer(c -> dimension.get()).when(nativePlayer).serverLevel();
        doAnswer(c -> dimension.get()).when(nativePlayer).level();
        doAnswer(c -> position.get()).when(nativePlayer).position();
        doNothing().when(nativePlayer).stopRiding();
        doReturn(false).when(nativePlayer).isSleeping();
        doNothing().when(nativePlayer).setYHeadRot(anyFloat());
        doNothing().when(nativePlayer).setCamera(any());
        nativePlayer.connection = mock(ServerGamePacketListenerImpl.class);
        when(overworld.getChunkSource()).thenReturn(mock(ServerChunkCache.class));
        when(nether.getChunkSource()).thenReturn(mock(ServerChunkCache.class));
        doAnswer(c -> { position.set(new Vec3(c.getArgument(0), c.getArgument(1), c.getArgument(2))); return null; })
                .when(nativePlayer.connection).teleport(anyDouble(), anyDouble(), anyDouble(), anyFloat(), anyFloat(), anySet());
        var origin = position.get();
        assertTrue(nativePlayer.teleportTo(overworld, 10.5, 64, 10.5, Set.of(), 0, 0));
        assertEquals(origin, stored().position());
        // Cross-dimension boolean overload calls the wrapped void overload before completing.
        doAnswer(c -> {
            var transition = (net.minecraft.world.level.portal.DimensionTransition)c.getArgument(0);
            dimension.set(transition.newLevel()); position.set(transition.pos()); return nativePlayer;
        }).when(nativePlayer).changeDimension(any(net.minecraft.world.level.portal.DimensionTransition.class));
        nativePlayer.teleportTo(nether, 20.5, 64, 20.5, Set.of(), 0, 0);
        assertEquals(previous, stored().position()); assertEquals("minecraft:overworld", stored().dimension());
    }

    @Test void deadFrozenAndAlreadyReturnedPlayersCannotOverwriteHistory() throws Exception {
        save("minecraft:overworld", previous);
        var saved = data.player(id).getCompound("back").copy();
        when(player.isAlive()).thenReturn(false);
        assertThrows(CommandSyntaxException.class, () -> back.goBack(player));
        when(player.isAlive()).thenReturn(true);
        try (var state = mockStatic(PlayerState.class)) {
            state.when(() -> PlayerState.frozen(player)).thenReturn(true);
            assertThrows(CommandSyntaxException.class, () -> back.goBack(player));
        }
        position.set(previous);
        assertThrows(CommandSyntaxException.class, () -> back.goBack(player));
        assertEquals(saved, data.player(id).getCompound("back"));
    }

    @Test void cancelledNativeDeathDoesNotReplaceHistory() throws Exception {
        save("minecraft:the_nether", previous);
        var nativePlayer = mock(ServerPlayer.class, CALLS_REAL_METHODS);
        doNothing().when(nativePlayer).gameEvent(any(net.minecraft.core.Holder.class));
        try (var hooks = mockStatic(net.neoforged.neoforge.common.CommonHooks.class)) {
            var damage = mock(net.minecraft.world.damagesource.DamageSource.class);
            hooks.when(() -> net.neoforged.neoforge.common.CommonHooks.onLivingDeath(nativePlayer, damage)).thenReturn(true);
            nativePlayer.die(damage);
        }
        assertEquals("minecraft:the_nether", stored().dimension());
        assertEquals(previous, stored().position());
    }
}
