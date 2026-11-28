package uk.co.crimecraft.crimeserveressentials.module.essentials;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import uk.co.crimecraft.crimeserveressentials.module.afk.ManualAfkService;
import uk.co.crimecraft.crimeserveressentials.module.chat.StyledText;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;

public final class NameplateService {
    private final Map<UUID, Map<UUID, NameplatePayload>> delivered = new HashMap<>();
    private final PermissionService permissions;
    private final ManualAfkService afk;
    private final BooleanSupplier enabled;
    public NameplateService(PermissionService permissions, ManualAfkService afk, BooleanSupplier enabled) {
        this.permissions = permissions; this.afk = afk; this.enabled = enabled;
    }
    NameplatePayload snapshot(ServerPlayer player) {
        String prefix = enabled.getAsBoolean() && permissions.has(player, Permissions.NAMETAG_PREFIX) ? permissions.prefix(player) : "";
        // Bound configured metadata too, before generating or serializing presentation.
        prefix = prefix.substring(0, Math.min(256, prefix.length())).strip();
        if (StyledText.plain(prefix).isBlank()) prefix = "";
        return new NameplatePayload(player.getUUID(), prefix, enabled.getAsBoolean() && afk.isAway(player));
    }
    public void registerEvents(IEventBus bus) {
        bus.addListener((ServerTickEvent.Post event) -> {
            if (event.getServer().getTickCount() % 20 != 0) return;
            var players = event.getServer().getPlayerList().getPlayers();
            var snapshots = new HashMap<UUID, NameplatePayload>();
            for (var player : players) snapshots.put(player.getUUID(), snapshot(player));
            delivered.keySet().retainAll(snapshots.keySet());
            for (var cache : delivered.values()) cache.keySet().retainAll(snapshots.keySet());
            for (var viewer : players) {
                for (var payload : snapshots.values()) send(viewer, payload);
            }
        });
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                delivered.remove(player.getUUID());
                // Fresh queries ensure joining viewers receive current values, not a stale cache.
                for (var other : player.getServer().getPlayerList().getPlayers()) send(player, snapshot(other));
            }
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                var clear = new NameplatePayload(player.getUUID(), "", false);
                for (var viewer : player.getServer().getPlayerList().getPlayers()) send(viewer, clear);
                delivered.remove(player.getUUID());
                for (var cache : delivered.values()) cache.remove(player.getUUID());
            }
        });
        bus.addListener((ServerStoppedEvent event) -> delivered.clear());
    }
    private void send(ServerPlayer viewer, NameplatePayload payload) {
        if (!viewer.connection.hasChannel(NameplatePayload.TYPE)) { delivered.remove(viewer.getUUID()); return; }
        var cache = delivered.computeIfAbsent(viewer.getUUID(), ignored -> new HashMap<>());
        if (uk.co.crimecraft.crimeserveressentials.module.utility.PlayerState.hidden(payload.player(), viewer.getUUID())) {
            cache.remove(payload.player()); return;
        }
        if (!payload.equals(cache.get(payload.player()))) {
            PacketDistributor.sendToPlayer(viewer, payload);
            cache.put(payload.player(), payload);
        }
    }
}
