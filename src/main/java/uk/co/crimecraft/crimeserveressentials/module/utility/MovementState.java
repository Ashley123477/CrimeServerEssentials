package uk.co.crimecraft.crimeserveressentials.module.utility;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import java.util.function.BooleanSupplier;

/** Store only our changes, with baselines so cleanup does not erase another mod's abilities. */
public final class MovementState {
    private static MovementState active;
    private static final String FLY = "CrimeServerEssentialsFlight";
    private static final String WALK_SPEED = "CrimeServerEssentialsWalkSpeed";
    private static final String WALK_ATTRIBUTE = "CrimeServerEssentialsWalkAttribute";
    private static final String FLY_SPEED = "CrimeServerEssentialsFlySpeed";
    private final PermissionService permissions;
    private final BooleanSupplier enabled;

    public MovementState(PermissionService permissions) {
        this(permissions, () -> EssentialsConfig.UTILITIES_ENABLED.get());
    }

    MovementState(PermissionService permissions, BooleanSupplier enabled) {
        this.permissions = permissions;
        this.enabled = enabled;
        active = this;
    }

    public static float flightMovementThreshold(ServerPlayer player, float vanilla) {
        return active == null ? vanilla : active.movementThreshold(player, vanilla);
    }

    float movementThreshold(ServerPlayer player, float vanilla) {
        var abilities = player.getAbilities();
        if (!enabled.getAsBoolean() || !abilities.mayfly || !abilities.flying || player.isFallFlying()
                || !player.getPersistentData().contains(FLY_SPEED)
                || !permissions.has(player, Permissions.SPEED_FLY)
                || hasFlight(player) && !permissions.has(player, Permissions.FLY)) return vanilla;
        float speed = abilities.getFlyingSpeed();
        if (!Float.isFinite(speed) || speed < 0 || speed > 0.5F) return vanilla;
        // Sprint flight accelerates by 2 * speed with 0.91 horizontal drag.
        // 30 * speed bounds its steady movement (2 / 0.09 * speed), with modest headroom.
        // Scale only the distance-squared threshold, retaining collision/teleport checks.
        float distance = speed * 30;
        return Math.max(vanilla, distance * distance);
    }

    public void registerEvents(IEventBus bus) {
        bus.addListener(this::tick);
        bus.addListener(this::login);
        bus.addListener(this::logout);
        bus.addListener(this::clonePlayer);
    }

    public boolean hasFlight(ServerPlayer player) { return player.getPersistentData().contains(FLY); }

    public void flight(ServerPlayer player, boolean enabled) {
        var data = player.getPersistentData();
        var abilities = player.getAbilities();
        if (enabled) {
            if (!data.contains(FLY)) data.putBoolean(FLY, abilities.mayfly && !nativeFlight(player));
            abilities.mayfly = true;
        } else if (data.contains(FLY)) {
            abilities.mayfly = data.getBoolean(FLY) || nativeFlight(player);
            if (!abilities.mayfly) abilities.flying = false;
            data.remove(FLY);
            player.fallDistance = 0;
        }
        player.onUpdateAbilities();
    }

    private void syncFlightSpeed(ServerPlayer player) {
        if (player.connection != null && player.connection.hasChannel(FlightSpeedPayload.TYPE)) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new FlightSpeedPayload(player.getPersistentData().contains(FLY_SPEED)));
        }
    }

    public void speed(ServerPlayer player, boolean flying, int value) {
        var data = player.getPersistentData();
        var abilities = player.getAbilities();
        String key = flying ? FLY_SPEED : WALK_SPEED;
        if (!data.contains(key)) data.putFloat(key, flying ? abilities.getFlyingSpeed() : abilities.getWalkingSpeed());
        // Essentials scale: 1 is vanilla, 0 is stopped, 10 is ten times vanilla.
        if (flying) abilities.setFlyingSpeed(value * 0.05F);
        else {
            var attribute = player.getAttribute(Attributes.MOVEMENT_SPEED);
            if (!data.contains(WALK_ATTRIBUTE)) data.putDouble(WALK_ATTRIBUTE, attribute.getBaseValue());
            abilities.setWalkingSpeed(value * 0.1F);
            attribute.setBaseValue(value * 0.1F);
        }
        player.onUpdateAbilities();
        if (flying) syncFlightSpeed(player);
    }

    private void resetSpeed(ServerPlayer player, boolean flying) {
        var data = player.getPersistentData();
        String key = flying ? FLY_SPEED : WALK_SPEED;
        if (!data.contains(key)) return;
        if (flying) player.getAbilities().setFlyingSpeed(data.getFloat(key));
        else {
            player.getAbilities().setWalkingSpeed(data.getFloat(key));
            if (data.contains(WALK_ATTRIBUTE)) {
                player.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(data.getDouble(WALK_ATTRIBUTE));
                data.remove(WALK_ATTRIBUTE);
            }
        }
        data.remove(key);
        player.onUpdateAbilities();
        if (flying) syncFlightSpeed(player);
    }

    private void cleanup(ServerPlayer player) {
        flight(player, false);
        resetSpeed(player, false);
        resetSpeed(player, true);
    }

    void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 20 != 0) return;
        boolean enabled = this.enabled.getAsBoolean();
        if (hasFlight(player)) {
            if (!enabled || !permissions.has(player, Permissions.FLY)) flight(player, false);
            else if (!player.getAbilities().mayfly) flight(player, true);
        }
        if (player.getPersistentData().contains(WALK_SPEED) && (!enabled || !permissions.has(player, Permissions.SPEED_WALK))) resetSpeed(player, false);
        if (player.getPersistentData().contains(FLY_SPEED) && (!enabled || !permissions.has(player, Permissions.SPEED_FLY))) resetSpeed(player, true);
    }

    void login(PlayerEvent.PlayerLoggedInEvent event) {
        // Clean persisted changes after restart/crash; flight and speed are deliberately session-only.
        if (event.getEntity() instanceof ServerPlayer player) cleanup(player);
    }

    void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) cleanup(player);
    }

    void clonePlayer(PlayerEvent.Clone event) {
        // Death/End return recreates the player. Remove markers copied by other mods too.
        Double walkBaseline = null;
        if (event.getOriginal() instanceof ServerPlayer original) {
            if (original.getPersistentData().contains(WALK_ATTRIBUTE)) walkBaseline = original.getPersistentData().getDouble(WALK_ATTRIBUTE);
            cleanup(original);
        }
        if (event.getEntity() instanceof ServerPlayer replacement) {
            cleanup(replacement);
            // Vanilla copies base attributes before firing Clone, but does not copy our markers.
            if (walkBaseline != null) replacement.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(walkBaseline);
        }
    }

    private static boolean nativeFlight(ServerPlayer player) {
        return player.isCreative() || player.isSpectator();
    }
}
