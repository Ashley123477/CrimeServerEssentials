package uk.co.crimecraft.crimeserveressentials.module.afk;

import com.mojang.logging.LogUtils;
import java.util.concurrent.TimeUnit;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;

public final class AfkService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static AfkService active;
    private final PermissionService permissions;
    private final AfkTracker tracker;
    private final java.util.function.BooleanSupplier essentialsEnabled;
    private AfkSettings settings;
    private int lastVanillaTimeout = -1;
    private boolean essentialsWasEnabled = true;

    public AfkService(PermissionService permissions, java.util.function.BooleanSupplier essentialsEnabled) {
        this(permissions, System::nanoTime, essentialsEnabled);
    }
    AfkService(PermissionService permissions, java.util.function.LongSupplier clock) { this(permissions, clock, () -> true); }
    AfkService(PermissionService permissions, java.util.function.LongSupplier clock, java.util.function.BooleanSupplier essentialsEnabled) {
        this.permissions = permissions;
        this.essentialsEnabled = essentialsEnabled;
        tracker = new AfkTracker(clock);
        active = this;
    }
    void applySettings(AfkSettings replacement) { settings = replacement; tracker.resetAll(); }
    public Runnable prepareReload(MinecraftServer server) {
        var replacement = AfkSettings.read(uk.co.crimecraft.crimeserveressentials.ConfigPaths.common());
        return () -> { applySettings(replacement); checkVanilla(server, true); };
    }
    public void registerEvents(IEventBus bus) {
        bus.addListener((ServerStartedEvent event) -> {
            settings = AfkSettings.configured();
            tracker.clear();
            event.getServer().getPlayerList().getPlayers().forEach(player -> tracker.login(player.getUUID()));
            checkVanilla(event.getServer(), true);
        });
        bus.addListener((ServerStoppedEvent event) -> { tracker.clear(); settings = null; lastVanillaTimeout = -1; });
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> tracker.login(event.getEntity().getUUID()));
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> tracker.logout(event.getEntity().getUUID()));
        bus.addListener((ServerTickEvent.Post event) -> tick(event.getServer()));
    }
    private void checkVanilla(MinecraftServer server, boolean force) {
        int timeout = server.getPlayerIdleTimeout();
        if (timeout > 0 && (force || timeout != lastVanillaTimeout))
            LOGGER.warn("Vanilla idle kicking is enabled (player-idle-timeout={}). It can kick players with crimeserveressentials.afk.exempt independently of CrimeServerEssentials. Set player-idle-timeout=0 in server.properties and restart. No file has been rewritten.", timeout);
        lastVanillaTimeout = timeout;
    }
    void tick(MinecraftServer server) {
        checkVanilla(server, false);
        if (!essentialsEnabled.getAsBoolean()) { essentialsWasEnabled = false; return; }
        if (!essentialsWasEnabled) { tracker.resetAll(); essentialsWasEnabled = true; }
        if (settings == null || !settings.enabled()) return;
        for (var player : java.util.List.copyOf(server.getPlayerList().getPlayers())) {
            // Re-query the current contextual LuckPerms cache at every decision; no OP/game-mode fallback.
            var decision = permissions.decision(player.getUUID(), Permissions.AFK_EXEMPT);
            if (decision.isEmpty()) { tracker.activity(player.getUUID()); continue; }
            var action = tracker.evaluate(player.getUUID(), settings, decision.get());
            if (action == AfkTracker.Action.WARN) player.sendSystemMessage(message(settings.warningMessage(), player));
            if (action == AfkTracker.Action.KICK) {
                // Check immediately before disconnect too (permission caches can change asynchronously).
                var finalDecision = permissions.decision(player.getUUID(), Permissions.AFK_EXEMPT);
                if (finalDecision.isEmpty() || finalDecision.get()) continue;
                LOGGER.info("AFK kick: {} idle for {} seconds ({} minutes).", player.getGameProfile().getName(),
                        TimeUnit.NANOSECONDS.toSeconds(tracker.idleNanos(player.getUUID())),
                        TimeUnit.NANOSECONDS.toMinutes(tracker.idleNanos(player.getUUID())));
                player.connection.disconnect(message(settings.kickMessage(), player));
                tracker.logout(player.getUUID());
            }
        }
    }
    private Component message(String template, ServerPlayer player) {
        long idle = tracker.idleNanos(player.getUUID());
        long remaining = tracker.remainingNanos(player.getUUID(), settings);
        return uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.notice("CRIME",template.replace("{player}", player.getGameProfile().getName())
                .replace("{idle_minutes}", Long.toString(TimeUnit.NANOSECONDS.toMinutes(idle)))
                .replace("{remaining_seconds}", Long.toString((remaining + 999_999_999L) / 1_000_000_000L)));
    }
    public static void activity(ServerPlayer player) {
        activity(player, true);
    }
    public static void activity(ServerPlayer player, boolean clearManual) {
        var module = active;
        if (module == null) return;
        // Chat enters on the networking thread; other hooks already run on the server thread.
        var server = player.getServer();
        if (server == null) return;
        Runnable update = () -> {
            if (server.getPlayerList().getPlayer(player.getUUID()) == player) {
                module.tracker.activity(player.getUUID());
                if (clearManual) ManualAfkService.activity(player);
            }
        };
        if (server.isSameThread()) update.run();
        else server.execute(update);
    }
}
