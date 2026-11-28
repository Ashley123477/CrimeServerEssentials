package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SpawnMobCommandsTest {
    private final Set<String> grants = new HashSet<>();
    private final AtomicBoolean enabled = new AtomicBoolean(true);
    private final AtomicInteger limit = new AtomicInteger(100);
    private final PermissionService permissions = mock(PermissionService.class);
    private final CommandSourceStack source = mock(CommandSourceStack.class);
    private final MinecraftServer server = mock(MinecraftServer.class);
    private final ServerLevel level = mock(ServerLevel.class), targetLevel = mock(ServerLevel.class);
    private final ServerPlayer player = mock(ServerPlayer.class), target = mock(ServerPlayer.class);
    private final PlayerList players = mock(PlayerList.class);
    private final List<Entity> created = new ArrayList<>();
    private final List<EntityType<?>> types = new ArrayList<>();
    private final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();

    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }

    @BeforeEach void setup() throws Exception {
        grants.add(Permissions.SPAWN_MOB);
        when(permissions.has(eq(source), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        when(source.isPlayer()).thenReturn(true);
        when(source.getEntity()).thenReturn(player);
        when(source.getPlayerOrException()).thenReturn(player);
        when(source.getServer()).thenReturn(server);
        when(source.getRotation()).thenReturn(Vec2.ZERO);
        when(player.getUUID()).thenReturn(UUID.randomUUID());
        when(target.getUUID()).thenReturn(UUID.randomUUID());
        when(player.serverLevel()).thenReturn(level);
        when(target.serverLevel()).thenReturn(targetLevel);
        when(target.position()).thenReturn(new Vec3(10, 80, 20));
        when(player.pick(100, 0, false)).thenReturn(new BlockHitResult(new Vec3(0.5, 64, 0.5), Direction.UP, new BlockPos(0, 63, 0), false));
        when(server.getPlayerList()).thenReturn(players);
        when(players.getPlayerByName("Target")).thenReturn(target);
        when(players.getPlayers()).thenReturn(List.of(target));
        var targetProfile = new GameProfile(target.getUUID(), "Target");
        when(target.getGameProfile()).thenReturn(targetProfile);
        for (var world : List.of(level, targetLevel)) {
            var border = mock(WorldBorder.class);
            when(world.getWorldBorder()).thenReturn(border);
            when(border.isWithinBounds(any(BlockPos.class))).thenReturn(true);
            when(border.isWithinBounds(any(AABB.class))).thenReturn(true);
            when(world.hasChunkAt(any())).thenReturn(true);
            when(world.isInWorldBounds(any())).thenReturn(true);
            when(world.noCollision(any(Entity.class))).thenReturn(true);
            when(world.getMinBuildHeight()).thenReturn(-64);
            when(world.getMaxBuildHeight()).thenReturn(320);
            when(world.addFreshEntity(any())).thenReturn(true);
        }
        new SpawnMobCommands(permissions, enabled::get, limit::get, (type, world) -> {
            types.add(type);
            var entity = mock(Entity.class);
            when(entity.getBoundingBox()).thenReturn(new AABB(0, 64, 0, 1, 66, 1));
            when(entity.startRiding(any(), eq(true))).thenReturn(true);
            created.add(entity);
            return entity;
        }).register(dispatcher);
    }

    @Test void defaultAmountSpawnsOneAtTargetedBlockAndReturnsEntityCount() throws Exception {
        assertEquals(1, dispatcher.execute("spawnmob zombie", source));
        assertEquals(List.of(EntityType.ZOMBIE), types);
        verify(created.getFirst()).moveTo(0.5, 64, 0.5, 0, 0);
        verify(level).addFreshEntity(created.getFirst());
    }

    @Test void amountAndNamespaceWorkWithoutQuotedArguments() throws Exception {
        assertEquals(3, dispatcher.execute("spawnmob minecraft:cave_spider 3", source));
        assertEquals(List.of(EntityType.CAVE_SPIDER, EntityType.CAVE_SPIDER, EntityType.CAVE_SPIDER), types);
    }

    @Test void consoleRequiresTargetAndUsesThatPlayersDimensionAndPosition() throws Exception {
        when(source.isPlayer()).thenReturn(false);
        when(source.getEntity()).thenReturn(null);
        grants.add(Permissions.others(Permissions.SPAWN_MOB));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("spawnmob cow", source));
        assertEquals(2, dispatcher.execute("spawnmob cow 2 Target", source));
        for (var entity : created) {
            verify(entity).moveTo(10, 80, 20, 0, 0);
            verify(targetLevel).addFreshEntity(entity);
        }
        verify(level, never()).addFreshEntity(any());
        verify(player, never()).pick(anyDouble(), anyFloat(), anyBoolean());
    }

    @Test void targetingRequiresOthersPermissionAndUnknownPlayersFailBeforeCreatingEntities() {
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("spawnmob cow 1 Target", source));
        grants.add(Permissions.others(Permissions.SPAWN_MOB));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("spawnmob cow 1 Missing", source));
        assertTrue(created.isEmpty());
    }

    @Test void stacksMatchEssentialsOrderAndLimitCountsEveryPassenger() throws Exception {
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("spawnmob pig,zombie 2", source));
        grants.add(Permissions.SPAWN_MOB_STACK);
        limit.set(4);
        assertEquals(4, dispatcher.execute("spawnmob pig,zombie 2", source));
        verify(created.get(1)).startRiding(created.get(0), true);
        verify(created.get(3)).startRiding(created.get(2), true);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("spawnmob pig,zombie 3", source));
        assertEquals(4, created.size());
    }

    @Test void invalidAmountsIdsAndSyntaxDoNotAddEntities() {
        for (String args : List.of("", "cow 0", "cow -1", "cow 101", "cow 2147483648", "cow NaN", "cow 1 Target extra",
                "not_a_mob", "player", "fishing_bobber", "cow:", "cow,,pig"))
            assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("spawnmob " + args, source), args);
        assertTrue(created.isEmpty());
        verify(level, never()).addFreshEntity(any());
    }

    @Test void parsedCommandRechecksRevokedPermissionsAndModuleSwitch() {
        var parsed = dispatcher.parse("spawnmob zombie", source);
        grants.clear();
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        grants.add(Permissions.SPAWN_MOB);
        enabled.set(false);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        assertTrue(created.isEmpty());
        assertFalse(dispatcher.getRoot().getChild("spawnmob").canUse(source));
    }

    @Test void opDoesNotGrantCommandWithoutLuckPerms() {
        grants.clear();
        when(source.hasPermission(4)).thenReturn(true);
        assertFalse(dispatcher.getRoot().getChild("spawnmob").canUse(source));
    }

    @Test void missedRaytraceAndInvalidLocationsFailBeforeCreatingEntities() {
        when(player.pick(100, 0, false)).thenReturn(BlockHitResult.miss(Vec3.ZERO, Direction.UP, BlockPos.ZERO));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("spawnmob zombie", source));
        grants.add(Permissions.others(Permissions.SPAWN_MOB));
        when(targetLevel.hasChunkAt(any())).thenReturn(false);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("spawnmob zombie 1 Target", source));
        assertTrue(created.isEmpty());
    }

    @Test void blockedOrOutOfBoundsEntityBoxesAreNotAdded() {
        when(level.noCollision(any(Entity.class))).thenReturn(false);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("spawnmob zombie", source));
        when(level.noCollision(any(Entity.class))).thenReturn(true);
        when(level.getWorldBorder().isWithinBounds(any(AABB.class))).thenReturn(false);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("spawnmob zombie", source));
        when(level.getWorldBorder().isWithinBounds(any(AABB.class))).thenReturn(true);
        when(level.getMaxBuildHeight()).thenReturn(65);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("spawnmob zombie", source));
        verify(level, never()).addFreshEntity(any());
    }

    @Test void entityJoinRejectionRemovesTheWholeRequestedBatch() {
        when(level.addFreshEntity(any())).thenReturn(true, false);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("spawnmob zombie 3", source));
        for (var entity : created) verify(entity).discard();
        verify(level, times(2)).addFreshEntity(any());
    }

    @Test void registryResolutionDistinguishesNamespaceFromVariantAndSupportsAliases() throws Exception {
        assertEquals(EntityType.ZOMBIE, SpawnMobCommands.parseSpec("minecraft:zombie").type());
        var baby = SpawnMobCommands.parseSpec("minecraft:zombie:baby");
        assertEquals(EntityType.ZOMBIE, baby.type()); assertEquals("baby", baby.data());
        assertEquals(EntityType.CAVE_SPIDER, SpawnMobCommands.parseSpec("CaveSpider").type());
        assertEquals(EntityType.ZOMBIFIED_PIGLIN, SpawnMobCommands.parseSpec("ZombiePigman").type());
        assertEquals(EntityType.MOOSHROOM, SpawnMobCommands.parseSpec("MushroomCow").type());
        assertThrows(CommandSyntaxException.class, () -> SpawnMobCommands.parseSpec("missingmod:zombie"));
    }

    @Test void commonVariantsApplyOnlyToCompatibleEntities() throws Exception {
        var cow = mock(Cow.class); var zombie = mock(Zombie.class); var sheep = mock(Sheep.class); var slime = mock(Slime.class);
        SpawnMobCommands.modifier(cow, "baby").run(); verify(cow).setBaby(true);
        SpawnMobCommands.modifier(zombie, "adult").run(); verify(zombie).setBaby(false);
        SpawnMobCommands.modifier(sheep, "light_blue").run(); verify(sheep).setColor(DyeColor.LIGHT_BLUE);
        SpawnMobCommands.modifier(sheep, "sheared").run(); verify(sheep).setSheared(true);
        SpawnMobCommands.modifier(slime, "4").run(); verify(slime).setSize(4, true);
        for (String data : List.of("0", "17", "giant")) assertThrows(CommandSyntaxException.class, () -> SpawnMobCommands.modifier(slime, data));
        assertThrows(CommandSyntaxException.class, () -> SpawnMobCommands.modifier(cow, "charged"));
        var creeper = mock(Creeper.class);
        SpawnMobCommands.modifier(creeper, "charged").run();
        verify(creeper).readAdditionalSaveData(argThat(tag -> tag.getBoolean("powered")));
    }

    @Test void initializationUsesNeoForgeCommandSpawnThenAppliesVariantBeforeAdding() throws Exception {
        var cow = mock(Cow.class);
        when(cow.getBoundingBox()).thenReturn(new AABB(0, 64, 0, 1, 66, 1));
        var otherDispatcher = new CommandDispatcher<CommandSourceStack>();
        new SpawnMobCommands(permissions, enabled::get, limit::get, (type, world) -> cow).register(otherDispatcher);
        try (var hooks = mockStatic(EventHooks.class)) {
            assertEquals(1, otherDispatcher.execute("spawnmob cow:baby", source));
            hooks.verify(() -> EventHooks.finalizeMobSpawn(cow, level, null, MobSpawnType.COMMAND, null));
            var order = inOrder(cow, level);
            order.verify(cow).setBaby(true);
            order.verify(level).addFreshEntity(cow);
        }
    }

    @Test void invalidVariantOnLaterStackEntryDoesNotFinalizeOrAddEarlierEntries() {
        grants.add(Permissions.SPAWN_MOB_STACK);
        try (var hooks = mockStatic(EventHooks.class)) {
            assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("spawnmob cow,pig:charged", source));
            hooks.verifyNoInteractions();
            verify(level, never()).addFreshEntity(any());
        }
        for (var entity : created) verify(entity).discard();
        assertFalse(SpawnMobBatch.defer(level, mock(Entity.class)));
    }

    @Test void zombieInitializationCannotHijackExistingChickensAndExplicitVariantsStillApply() throws Exception {
        var zombie = mock(Zombie.class);
        when(zombie.getBoundingBox()).thenReturn(new AABB(0, 64, 0, 1, 66, 1));
        when(level.getRandom()).thenReturn(net.minecraft.util.RandomSource.create(7));
        var otherDispatcher = new CommandDispatcher<CommandSourceStack>();
        new SpawnMobCommands(permissions, enabled::get, limit::get, (type, world) -> zombie).register(otherDispatcher);
        try (var hooks = mockStatic(EventHooks.class)) {
            assertEquals(1, otherDispatcher.execute("spawnmob zombie:baby", source));
            hooks.verify(() -> EventHooks.finalizeMobSpawn(eq(zombie), eq(level), isNull(), eq(MobSpawnType.COMMAND),
                    argThat(data -> data instanceof Zombie.ZombieGroupData group && !group.canSpawnJockey)));
            verify(zombie).setBaby(true);
            verify(level).addFreshEntity(zombie);
        }
    }

    @Test void failedStackingDiscardsEveryCreatedEntityBeforeWorldInsertion() {
        grants.add(Permissions.SPAWN_MOB_STACK);
        var otherDispatcher = new CommandDispatcher<CommandSourceStack>();
        var first = mock(Entity.class); var second = mock(Entity.class);
        var sequence = new java.util.ArrayDeque<>(List.of(first, second));
        new SpawnMobCommands(permissions, enabled::get, limit::get, (type, world) -> sequence.remove()).register(otherDispatcher);
        assertThrows(CommandSyntaxException.class, () -> otherDispatcher.execute("spawnmob pig,cow", source));
        verify(first).discard(); verify(second).discard();
        verify(level, never()).addFreshEntity(any());
        assertFalse(SpawnMobBatch.defer(level, mock(Entity.class)));
    }

    private List<String> suggestions(String input) throws Exception {
        return dispatcher.getCompletionSuggestions(dispatcher.parse(input, source)).get().getList().stream().map(s -> s.getText()).toList();
    }

    @Test void completionHandlesIdsVariantsStacksCountsAndPermittedPlayers() throws Exception {
        assertTrue(suggestions("spawnmob ").containsAll(List.of("zombie", "minecraft:zombie")));
        assertTrue(suggestions("spawnmob minecraft:zombie:").contains("minecraft:zombie:baby"));
        assertTrue(suggestions("spawnmob cow 1 ").isEmpty());
        grants.add(Permissions.others(Permissions.SPAWN_MOB));
        assertEquals(List.of("Target"), suggestions("spawnmob cow 1 "));
        assertTrue(suggestions("spawnmob pig,").isEmpty());
        grants.add(Permissions.SPAWN_MOB_STACK);
        assertTrue(suggestions("spawnmob pig,zom").contains("zombie"));
        limit.set(4);
        assertEquals(List.of("1"), suggestions("spawnmob cow "));
        limit.set(6);
        assertEquals(List.of("1"), suggestions("spawnmob pig,zombie "));
        grants.clear();
        assertTrue(suggestions("spawnmob ").isEmpty());
    }

    @Test void hiddenTargetsAreNeitherSuggestedNorAccepted() throws Exception {
        grants.add(Permissions.others(Permissions.SPAWN_MOB));
        try (var visibility = mockStatic(PlayerState.class)) {
            visibility.when(() -> PlayerState.hiddenFrom(target, player)).thenReturn(true);
            assertTrue(suggestions("spawnmob cow 1 ").isEmpty());
            assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("spawnmob cow 1 Target", source));
            assertTrue(created.isEmpty());
        }
    }
}
