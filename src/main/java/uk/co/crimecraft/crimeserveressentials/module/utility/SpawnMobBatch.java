package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Stages initialization spawns and passengers before any requested entity enters the world. */
public final class SpawnMobBatch implements AutoCloseable {
    private static final ThreadLocal<SpawnMobBatch> ACTIVE = new ThreadLocal<>();
    private final ServerLevel level;
    private final int limit;
    private final List<Entity> entities = new ArrayList<>();
    private final Set<Entity> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    private Entity adding;
    private boolean committed;
    private String rejection;

    SpawnMobBatch(ServerLevel level, int limit) {
        if (ACTIVE.get() != null) throw new IllegalStateException("Nested mob spawning is not supported.");
        this.level = level;
        this.limit = limit;
        ACTIVE.set(this);
    }

    /** Called before ServerLevel's normal addition path, which still runs at commit time. */
    public static boolean defer(ServerLevel level, Entity entity) {
        var batch = ACTIVE.get();
        if (batch == null || batch.adding == entity) return false;
        batch.include(entity);
        if (level != batch.level) batch.reject("Mob initialization attempted to spawn in another world.");
        return true;
    }

    void include(Entity entity) {
        if (!seen.contains(entity) && entity.isAddedToLevel()) reject("Mob initialization attempted to reuse an existing world entity.");
        if (seen.add(entity)) entities.add(entity);
        if (entities.size() > limit) reject("Spawn limit is " + limit + " entities per command, including generated mobs and passengers.");
    }

    private void reject(String message) { rejection = message; throw new IllegalStateException(message); }

    private void collectPassengers() {
        for (int i = 0; i < entities.size(); i++) {
            var entity = entities.get(i);
            for (var passenger : entity.getPassengers()) {
                include(passenger);
                entity.positionRider(passenger);
            }
        }
    }

    private void validate(Entity entity) {
        var box = entity.getBoundingBox();
        if (entity.isRemoved() || !level.hasChunkAt(BlockPos.containing(box.getCenter()))
                || !level.noCollision(entity) || !level.getWorldBorder().isWithinBounds(box)
                || box.minY < level.getMinBuildHeight() || box.maxY > level.getMaxBuildHeight())
            throw new IllegalStateException("There is not enough space for the requested mobs at that location.");
    }

    int commit() {
        // A mod callback may catch a staging exception; that cannot make the batch admissible again.
        if (rejection != null) throw new IllegalStateException(rejection);
        collectPassengers();
        for (var entity : entities) validate(entity);
        // A normal join/on-added callback may itself spawn an entity. Stage and validate that too.
        for (int i = 0; i < entities.size(); i++) {
            var entity = entities.get(i);
            validate(entity);
            adding = entity;
            try {
                if (!level.addFreshEntity(entity)) throw new IllegalStateException("The server prevented spawning a requested entity.");
                if (rejection != null) throw new IllegalStateException(rejection);
            } finally { adding = null; }
            collectPassengers();
        }
        committed = true;
        return entities.size();
    }

    @Override public void close() {
        ACTIVE.remove();
        if (!committed) {
            // Collect attached passengers even if finalization or stacking threw before validation.
            for (int i = 0; i < entities.size(); i++)
                for (var passenger : entities.get(i).getPassengers())
                    if (!passenger.isAddedToLevel() && seen.add(passenger)) entities.add(passenger);
            for (var entity : entities) entity.discard();
        }
    }
}
