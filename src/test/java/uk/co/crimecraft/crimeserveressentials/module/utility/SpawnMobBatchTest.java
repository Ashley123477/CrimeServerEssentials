package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.lang.reflect.InvocationTargetException;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SpawnMobBatchTest {
    private final ServerLevel level = mock(ServerLevel.class);
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void setup() {
        var border = mock(WorldBorder.class);
        when(level.getWorldBorder()).thenReturn(border);
        when(border.isWithinBounds(any(AABB.class))).thenReturn(true);
        when(level.hasChunkAt(any())).thenReturn(true);
        when(level.noCollision(any(Entity.class))).thenReturn(true);
        when(level.getMinBuildHeight()).thenReturn(-64);
        when(level.getMaxBuildHeight()).thenReturn(320);
        when(level.addFreshEntity(any())).thenReturn(true);
    }
    private Entity entity() {
        var entity = mock(Entity.class);
        when(entity.getBoundingBox()).thenReturn(new AABB(0, 64, 0, 1, 66, 1));
        return entity;
    }
    private boolean initializeSpawn(Entity entity) throws Exception {
        // Invoke the actual transformed private addition method: preflight must return before world insertion.
        var method = ServerLevel.class.getDeclaredMethod("addEntity", Entity.class);
        method.setAccessible(true);
        try { return (boolean) method.invoke(level, entity); }
        catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof RuntimeException cause) throw cause;
            throw failure;
        }
    }

    @Test void initializationSpawnsAreDeferredThenAddedExactlyOnceAndCounted() throws Exception {
        var zombie = entity(); var chicken = entity();
        try (var batch = new SpawnMobBatch(level, 2)) {
            batch.include(zombie);
            assertTrue(initializeSpawn(chicken));
            verify(level, never()).addFreshEntity(any());
            assertEquals(2, batch.commit());
        }
        verify(level).addFreshEntity(zombie); verify(level).addFreshEntity(chicken);
        verify(chicken, never()).discard();
        assertFalse(SpawnMobBatch.defer(level, entity()), "Scope must be released after success");
    }

    @Test void generatedEntitiesExceedingLimitAreAllDiscardedWithoutInsertion() throws Exception {
        var root = entity(); var generated = entity();
        try (var batch = new SpawnMobBatch(level, 1)) {
            batch.include(root);
            assertThrows(IllegalStateException.class, () -> initializeSpawn(generated));
            assertThrows(IllegalStateException.class, batch::commit, "Caught initialization errors must still invalidate the batch");
        }
        verify(root).discard(); verify(generated).discard();
        verify(level, never()).addFreshEntity(any());
        assertFalse(SpawnMobBatch.defer(level, entity()));
    }

    @Test void collisionFailureAlsoDiscardsGeneratedEntitiesAndAttachedPassengers() throws Exception {
        var root = entity(); var chicken = entity(); var passenger = entity();
        when(root.getPassengers()).thenReturn(List.of(passenger));
        when(level.noCollision(passenger)).thenReturn(false);
        try (var batch = new SpawnMobBatch(level, 3)) {
            batch.include(root); initializeSpawn(chicken);
            assertThrows(IllegalStateException.class, batch::commit);
        }
        for (var entity : List.of(root, chicken, passenger)) verify(entity).discard();
        verify(level, never()).addFreshEntity(any());
    }

    @Test void generatedPassengersAreAddedOnceAndRespectTheSameLimit() {
        var spider = entity(); var skeleton = entity();
        when(spider.getPassengers()).thenReturn(List.of(skeleton));
        try (var batch = new SpawnMobBatch(level, 2)) {
            batch.include(spider); batch.include(skeleton);
            assertEquals(2, batch.commit());
        }
        verify(level).addFreshEntity(spider); verify(level).addFreshEntity(skeleton);
        try (var batch = new SpawnMobBatch(level, 1)) {
            batch.include(spider);
            assertThrows(IllegalStateException.class, batch::commit);
        }
    }

    @Test void joinCancellationRollsBackPreviouslyAddedEntitiesAndReleasesScope() throws Exception {
        var root = entity(); var generated = entity();
        when(level.addFreshEntity(generated)).thenReturn(false);
        try (var batch = new SpawnMobBatch(level, 2)) {
            batch.include(root); initializeSpawn(generated);
            assertThrows(IllegalStateException.class, batch::commit);
        }
        verify(root).discard(); verify(generated).discard();
        assertFalse(SpawnMobBatch.defer(level, entity()));
    }

    @Test void crossWorldInitializationFailsWithoutLeavingGeneratedEntities() {
        var root = entity(); var generated = entity();
        try (var batch = new SpawnMobBatch(level, 2)) {
            batch.include(root);
            assertThrows(IllegalStateException.class, () -> SpawnMobBatch.defer(mock(ServerLevel.class), generated));
        }
        verify(root).discard(); verify(generated).discard();
    }

    @Test void callbackSpawnsDuringCommitAreAlsoCountedValidatedAndRolledBack() {
        var root = entity(); var generated = entity();
        when(level.addFreshEntity(root)).thenAnswer(call -> {
            assertFalse(SpawnMobBatch.defer(level, root), "Only the current commit is allowed through");
            SpawnMobBatch.defer(level, generated);
            return true;
        });
        try (var batch = new SpawnMobBatch(level, 1)) {
            batch.include(root);
            assertThrows(IllegalStateException.class, batch::commit);
        }
        verify(root).discard(); verify(generated).discard();
        verify(level, never()).addFreshEntity(generated);
    }

    @Test void existingWorldEntitiesAreNeverOwnedOrDiscardedByAFailedBatch() throws Exception {
        var root = entity(); var existing = entity();
        when(existing.isAddedToLevel()).thenReturn(true);
        when(root.getPassengers()).thenReturn(List.of(existing));
        try (var batch = new SpawnMobBatch(level, 2)) {
            batch.include(root);
            assertThrows(IllegalStateException.class, () -> initializeSpawn(existing));
            assertThrows(IllegalStateException.class, batch::commit);
        }
        verify(root).discard(); verify(existing, never()).discard();
        verify(level, never()).addFreshEntity(any());
    }

    @Test void joinCallbacksCannotSwallowALimitFailureAndCommitTheBatch() {
        var root = entity(); var generated = entity();
        when(level.addFreshEntity(root)).thenAnswer(call -> {
            try { SpawnMobBatch.defer(level, generated); }
            catch (IllegalStateException ignored) { /* Simulate a mod that handles its own spawn failure. */ }
            return true;
        });
        try (var batch = new SpawnMobBatch(level, 1)) {
            batch.include(root);
            assertThrows(IllegalStateException.class, batch::commit);
        }
        verify(root).discard(); verify(generated).discard();
        verify(level, never()).addFreshEntity(generated);
    }
}
