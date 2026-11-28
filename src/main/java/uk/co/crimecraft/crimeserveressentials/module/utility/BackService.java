package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import static uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.error;

/** One persistent return point per UUID. Nested native teleport calls commit only once. */
public final class BackService {
    private static BackService active;
    private final BooleanSupplier enabled;
    private final Function<MinecraftServer, AdminData> storage;
    private final ThreadLocal<Set<UUID>> tracking = ThreadLocal.withInitial(HashSet::new);

    public BackService(BooleanSupplier enabled) { this(enabled, AdminData::get); }
    BackService(BooleanSupplier enabled, Function<MinecraftServer, AdminData> storage) {
        this.enabled = enabled;
        this.storage = storage;
    }

    record Location(String dimension, Vec3 position, float yaw, float pitch) {
        static Location capture(ServerPlayer player) {
            return new Location(player.serverLevel().dimension().location().toString(), player.position(), player.getYRot(), player.getXRot());
        }
        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putString("dimension", dimension);
            tag.putDouble("x", position.x); tag.putDouble("y", position.y); tag.putDouble("z", position.z);
            tag.putFloat("yaw", yaw); tag.putFloat("pitch", pitch);
            return tag;
        }
        static Location read(CompoundTag tag) throws CommandSyntaxException {
            if (!tag.contains("dimension", Tag.TAG_STRING) || ResourceLocation.tryParse(tag.getString("dimension")) == null
                    || !tag.contains("x", Tag.TAG_DOUBLE) || !tag.contains("y", Tag.TAG_DOUBLE) || !tag.contains("z", Tag.TAG_DOUBLE)
                    || !tag.contains("yaw", Tag.TAG_FLOAT) || !tag.contains("pitch", Tag.TAG_FLOAT))
                throw error("Your saved return location is invalid.");
            return new Location(tag.getString("dimension"), new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z")), tag.getFloat("yaw"), tag.getFloat("pitch"));
        }
        boolean samePosition(Location other) {
            return dimension.equals(other.dimension) && position.distanceToSqr(other.position) < 1.0e-10;
        }
    }

    void remember(ServerPlayer player, Location location) {
        var data = storage.apply(player.getServer());
        data.player(player.getUUID()).put("back", location.save());
        data.setDirty();
    }

    public static <T> T trackTeleport(ServerPlayer player, Supplier<T> teleport) {
        var service = active;
        if (service == null || !service.enabled.getAsBoolean() || !player.isAlive() || PlayerState.frozen(player)) return teleport.get();
        var nested = service.tracking.get();
        if (!nested.add(player.getUUID())) return teleport.get();
        try {
            var before = Location.capture(player);
            T result = teleport.get();
            if (!Boolean.FALSE.equals(result) && !before.samePosition(Location.capture(player))) service.remember(player, before);
            return result;
        } finally {
            nested.remove(player.getUUID());
            if (nested.isEmpty()) service.tracking.remove();
        }
    }

    public static void rememberDeath(ServerPlayer player) {
        var service = active;
        if (service != null && service.enabled.getAsBoolean()) service.remember(player, Location.capture(player));
    }

    void goBack(ServerPlayer player) throws CommandSyntaxException {
        if (!enabled.getAsBoolean()) throw error("The Essentials module is disabled.");
        if (!player.isAlive()) throw error("Respawn before using /back.");
        if (PlayerState.frozen(player)) throw error("You cannot use /back while frozen.");
        var data = storage.apply(player.getServer()).player(player.getUUID());
        if (!data.contains("back", Tag.TAG_COMPOUND)) throw error("You have no previous teleport or death location.");
        var destination = Location.read(data.getCompound("back"));
        var level = player.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(destination.dimension)));
        if (level == null) throw error("Your saved return dimension is unavailable.");
        var before = Location.capture(player);
        if (before.samePosition(destination)) throw error("You are already at your return location.");
        var nested = tracking.get();
        boolean added = nested.add(player.getUUID());
        try {
            TravelCommands.teleport(player, level, destination.position, destination.yaw, destination.pitch);
            if (!destination.samePosition(Location.capture(player))) throw error("The return teleport was cancelled; your saved location was kept.");
            remember(player, before);
        } finally {
            if (added) nested.remove(player.getUUID());
            if (nested.isEmpty()) tracking.remove();
        }
    }

    public void registerEvents(IEventBus bus) {
        bus.addListener((ServerAboutToStartEvent event) -> active = this);
        bus.addListener((ServerStoppedEvent event) -> { if (active == this) active = null; tracking.remove(); });
    }
}
