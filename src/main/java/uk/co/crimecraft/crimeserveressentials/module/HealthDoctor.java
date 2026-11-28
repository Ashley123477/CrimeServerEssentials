package uk.co.crimecraft.crimeserveressentials.module;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.commands.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.module.audit.AuditService;
import uk.co.crimecraft.crimeserveressentials.module.snapshot.SnapshotModule;
import uk.co.crimecraft.crimeserveressentials.permission.*;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.*;

/** File metadata is sampled off-thread; live state and permissions are read on the server thread. */
public final class HealthDoctor {
    private static final String NODE = Permissions.PREFIX + "doctor", ALERTS = NODE + ".alerts";
    private final PermissionService permissions;
    private CompletableFuture<Disk> disk;
    private ExecutorService worker;
    private MinecraftServer owner;
    private long nextSample, nextAlert;
    private boolean wasUnhealthy;
    private final Set<UUID> requests = new HashSet<>();
    private boolean consoleRequest;
    record Disk(long free, long audit, long snapshots, String error) {}
    public HealthDoctor(PermissionService permissions) { this.permissions = permissions; }
    public boolean allowed(CommandSourceStack source) { return permissions.has(source, NODE); }
    public void register(com.mojang.brigadier.CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("csessentials")
                .requires(s -> allowed(s) || permissions.has(s, Permissions.RELOAD))
                .then(Commands.literal("doctor").requires(this::allowed).executes(c -> diagnose(c.getSource()))));
    }
    private int diagnose(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (!allowed(source)) throw uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.error("Missing doctor permission.");
        if (owner != source.getServer() || worker == null) throw uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.error("Health service is starting or stopping.");
        var viewer = source.getEntity() instanceof ServerPlayer p ? p : null;
        if (viewer == null ? consoleRequest : !requests.add(viewer.getUUID())) throw uk.co.crimecraft.crimeserveressentials.module.utility.CommandSupport.error("A health request is already pending.");
        if (viewer == null) consoleRequest = true;
        var server = owner;
        sample().whenComplete((result, failure) -> server.execute(() -> {
            if (owner != server) return;
            if (viewer == null) consoleRequest = false; else requests.remove(viewer.getUUID());
            if (!allowed(source) || viewer != null && server.getPlayerList().getPlayer(viewer.getUUID()) != viewer) return;
            Disk storage = failure == null ? result : new Disk(-1, 0, 0, "Cannot read world volume");
            var problems = problems(storage);
            send(source, title("CRIME", "SERVER DOCTOR").append(text(problems.isEmpty() ? " • HEALTHY" : " • NEEDS ATTENTION", problems.isEmpty() ? GREEN : RED)));
            var audit = AuditService.active(); var snapshots = SnapshotModule.active();
            send(source, text("Audit: " + (audit == null ? (EssentialsConfig.AUDIT_ENABLED.get() ? "UNAVAILABLE" : "disabled") : audit.status()), TEXT));
            send(source, text("Snapshots: " + (snapshots == null ? (EssentialsConfig.SNAPSHOTS_ENABLED.get() ? "UNAVAILABLE" : "disabled") : snapshots.healthStatus()), TEXT));
            send(source, text("World volume free: " + size(storage.free()) + " • audit DB/WAL/SHM: " + size(storage.audit()) + " • snapshots DB/WAL/SHM: " + size(storage.snapshots()), TEXT));
            send(source, text("LuckPerms: " + (luckPerms() ? "available" : "UNAVAILABLE") + " • Curios: " + optional("curios") + " • CEconomy: " + optional("ceconomy"), TEXT));
            for (var problem : problems) send(source, text(problem, AMBER));
            send(source, text("Failure counts cover this server session. Back up the world and SQLite databases together.", MUTED));
        }));
        send(source, notice("CRIME", "Checking storage and protection services..."));
        return 1;
    }
    private static String optional(String id) { return net.neoforged.fml.ModList.get().isLoaded(id) ? "installed" : "not installed (optional)"; }
    private static boolean luckPerms() { try { return net.luckperms.api.LuckPermsProvider.get() != null; } catch (IllegalStateException unavailable) { return false; } }
    private static String size(long bytes) { return bytes < 0 ? "unknown" : String.format(Locale.ROOT, "%.1f MiB", bytes / 1048576.0); }
    static long databaseSize(Path path) throws java.io.IOException {
        long total = 0;
        for (String suffix : List.of("", "-wal", "-shm")) {
            try { total += Files.size(Path.of(path.toString() + suffix)); }
            catch (NoSuchFileException absent) { /* SQLite may checkpoint/delete WAL between checks. */ }
        }
        return total;
    }
    private CompletableFuture<Disk> sample() {
        if (disk != null && !disk.isDone()) return disk;
        Path world = owner.getWorldPath(LevelResource.ROOT);
        disk = CompletableFuture.supplyAsync(() -> {
            try {
                Path data = world.resolve("crimeserveressentials");
                return new Disk(Files.getFileStore(world).getUsableSpace(), databaseSize(data.resolve("audit.sqlite")), databaseSize(data.resolve("inventory-snapshots.sqlite")), "");
            } catch (Exception failure) { return new Disk(-1, 0, 0, "Cannot read world storage metadata: " + failure.getClass().getSimpleName()); }
        }, worker);
        return disk;
    }
    private List<String> problems(Disk storage) {
        var result = new ArrayList<String>();
        if (!storage.error().isEmpty()) result.add(storage.error());
        if (storage.free() >= 0 && storage.free() < EssentialsConfig.HEALTH_DISK_MIB.get() * 1048576L) result.add("World volume is below the configured free-space threshold.");
        if (!luckPerms()) result.add("LuckPerms is unavailable; player permissions fail closed.");
        var audit = AuditService.active();
        if (EssentialsConfig.AUDIT_ENABLED.get() && (audit == null || !audit.healthy())) result.add("Audit storage/capture needs attention.");
        if (audit != null) {
            var stats = audit.store().statistics();
            if (stats.queued() >= EssentialsConfig.AUDIT_QUEUE.get() * 3L / 4) result.add("Audit queue is at least 75% full.");
            if (stats.bufferedBytes() >= stats.bufferLimit() * 3 / 4) result.add("Audit pending payload memory budget is at least 75% full.");
        }
        var snapshots = SnapshotModule.active();
        if (EssentialsConfig.SNAPSHOTS_ENABLED.get() && (snapshots == null || !snapshots.healthy())) result.add("Snapshot storage/capture needs attention.");
        if (snapshots != null && snapshots.pressured()) result.add("Snapshot queue or memory buffer is at least 75% full.");
        return result;
    }
    /** First failure immediately, repeated failures every five minutes, recovery once. */
    static boolean shouldAlert(boolean unhealthy, boolean previous, long now, long deadline) {
        return unhealthy ? !previous || now >= deadline : previous;
    }
    public void registerEvents(IEventBus bus) {
        bus.addListener((ServerAboutToStartEvent e) -> {
            owner = e.getServer(); nextSample = Long.MAX_VALUE; nextAlert = 0; wasUnhealthy = false;
            worker = Executors.newSingleThreadExecutor(r -> { var t = new Thread(r, "Crime health metadata"); t.setDaemon(true); return t; });
        });
        bus.addListener((ServerStartedEvent e) -> nextSample = System.nanoTime() + TimeUnit.SECONDS.toNanos(30));
        bus.addListener((ServerStoppingEvent e) -> {
            owner = null; disk = null; requests.clear(); consoleRequest = false;
            if (worker != null) worker.shutdownNow(); worker = null;
        });
        bus.addListener((ServerTickEvent.Post e) -> {
            long now = System.nanoTime();
            if (owner != e.getServer() || worker == null || now < nextSample) return;
            nextSample = now + TimeUnit.SECONDS.toNanos(30);
            var server = owner;
            sample().thenAccept(storage -> server.execute(() -> {
                if (owner != server || !EssentialsConfig.HEALTH_ALERTS.get()) return;
                var problems = problems(storage); boolean unhealthy = !problems.isEmpty(); long time = System.nanoTime();
                if (shouldAlert(unhealthy, wasUnhealthy, time, nextAlert)) {
                    String message = unhealthy ? "Server protection needs attention: " + String.join(" ", problems) + " Run /cse doctor." : "Server protection health has recovered.";
                    com.mojang.logging.LogUtils.getLogger().info(message);
                    for (var player : server.getPlayerList().getPlayers()) if (permissions.has(player, ALERTS)) player.sendSystemMessage(notice("CRIME", message));
                    nextAlert = time + TimeUnit.MINUTES.toNanos(5);
                }
                wasUnhealthy = unhealthy;
            }));
        });
    }
}
