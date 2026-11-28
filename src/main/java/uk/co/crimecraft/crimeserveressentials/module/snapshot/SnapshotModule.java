package uk.co.crimecraft.crimeserveressentials.module.snapshot;

import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import net.minecraft.commands.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.module.EssentialsModule;
import uk.co.crimecraft.crimeserveressentials.module.utility.InspectedInventory;
import uk.co.crimecraft.crimeserveressentials.module.utility.InspectionLabelsPayload;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.*;

public final class SnapshotModule implements EssentialsModule {
    public static final String VIEW = "crimeserveressentials.snapshots.view";
    public static final String RESTORE = "crimeserveressentials.snapshots.restore";
    public static final String COPY = "crimeserveressentials.snapshots.copy";
    private static final long INTERVAL = TimeUnit.MINUTES.toNanos(15);
    private static final java.time.format.DateTimeFormatter TIME = java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss 'UTC'").withZone(java.time.ZoneOffset.UTC);
    private final PermissionService permissions;
    private final java.util.function.BooleanSupplier switchEnabled;
    private static SnapshotModule active;
    private SnapshotStore store;
    private final Map<UUID,Long> deathCaptures = new HashMap<>();
    private final Set<UUID> safetyCaptures = new HashSet<>();
    private MinecraftServer server;
    private final Map<UUID, Long> due = new LinkedHashMap<>();
    private final Set<UUID> captures = new HashSet<>(), requests = new HashSet<>(), applying = new HashSet<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();
    private final Map<UUID, Preview> previews = new HashMap<>();
    private final Map<UUID, UUID> cancellationTokens = new HashMap<>();
    private long generation;
    private long nextPurge;
    private double lastCaptureMs, maxCaptureMs;
    private long captureFailures;
    private record Preview(UUID token, ServerPlayer recipient, SnapshotStore.Snapshot snapshot, CompoundTag before, boolean copy, long expires) {}

    public SnapshotModule(PermissionService permissions) { this(permissions, () -> EssentialsConfig.SNAPSHOTS_ENABLED.get()); }
    SnapshotModule(PermissionService permissions, java.util.function.BooleanSupplier switchEnabled) { this.permissions = permissions; this.switchEnabled = switchEnabled; }
    @Override public String id() { return "snapshots"; }
    @Override public boolean enabled() { return switchEnabled.getAsBoolean(); }
    void start(MinecraftServer owner, java.nio.file.Path file) {
        server = owner; store = new SnapshotStore(file); active = this; captureFailures = 0;
        nextPurge = System.nanoTime() + TimeUnit.HOURS.toNanos(1);
    }
    void stop() {
        var old = store; store = null; server = null; if(active == this) active = null; deathCaptures.clear(); safetyCaptures.clear();
        due.clear(); captures.clear(); requests.clear(); applying.clear(); cooldown.clear(); previews.clear(); cancellationTokens.clear(); generation++;
        if (old != null) old.close();
    }
    @Override public Runnable prepareReload(MinecraftServer server) { return () -> { previews.clear(); cancellationTokens.clear(); generation++; }; }
    private void cancel(UUID actor) { previews.remove(actor); cancellationTokens.remove(actor); }
    @Override public void registerEvents(IEventBus bus) {
        bus.addListener((ServerAboutToStartEvent event) -> {
            if (!enabled()) return;
            start(event.getServer(), event.getServer().getWorldPath(LevelResource.ROOT).resolve("crimeserveressentials/inventory-snapshots.sqlite"));
        });
        bus.addListener((ServerStoppingEvent event) -> {
            // State is detached before draining: no late callbacks can alter inventories.
            stop();
        });
        bus.addListener((ServerTickEvent.Post event) -> tick(System.nanoTime()));
        bus.addListener(net.neoforged.bus.api.EventPriority.LOWEST, false,
                net.neoforged.neoforge.event.entity.living.LivingDeathEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player && store != null && EssentialsConfig.SNAPSHOT_DEATH.get()) captureDeath(player, System.nanoTime());
        });
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (store != null && event.getEntity() instanceof ServerPlayer p) schedule(p, System.nanoTime());
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            var id = event.getEntity().getUUID(); due.remove(id); cooldown.remove(id); cancel(id);
            previews.values().removeIf(preview -> preview.recipient().getUUID().equals(id));
        });
    }
    public static SnapshotModule active() { return active; }
    public String healthStatus() { return store == null ? "Storage unavailable" : store.status() + String.format(Locale.ROOT, "; capture last/max=%.2f/%.2f ms; capture failures=%d", lastCaptureMs, maxCaptureMs, captureFailures); }
    public boolean healthy() { return store != null && store.statistics().ready() && store.statistics().failures() == 0 && captureFailures == 0; }
    public boolean pressured() { return store != null && (store.statistics().queued() >= 96 || store.statistics().bufferedBytes() >= 48L * 1024 * 1024); }
    void captureDeath(ServerPlayer player, long now) {
        if (now < deathCaptures.getOrDefault(player.getUUID(), 0L)) return;
        deathCaptures.put(player.getUUID(), now + TimeUnit.SECONDS.toNanos(EssentialsConfig.SNAPSHOT_DEATH_COOLDOWN.get()));
        saveSafety(player, "before_death");
    }
    private CompletableFuture<Long> saveSafety(ServerPlayer player, String reason) {
        if (store == null || !safetyCaptures.add(player.getUUID())) {
            captureFailures++;
            com.mojang.logging.LogUtils.getLogger().warn("Cannot capture {} snapshot for {}: storage unavailable or backup already pending", reason, player.getUUID());
            return CompletableFuture.failedFuture(new IllegalStateException("Snapshot storage unavailable or backup already pending"));
        }
        var database = store; var owner = server;
        CompletableFuture<Long> saved;
        try { saved = database.save(player.getUUID(), player.getGameProfile().getName(), capture(player), reason, System.currentTimeMillis(), true); }
        catch (Exception failure) { saved = CompletableFuture.failedFuture(failure); }
        saved.whenComplete((id, failure) -> owner.execute(() -> {
            if (store != database) return;
            safetyCaptures.remove(player.getUUID());
            if (failure != null) { captureFailures++; com.mojang.logging.LogUtils.getLogger().error("Cannot save {} snapshot for {}", reason, player.getUUID(), failure); }
        }));
        return saved;
    }
    /** Null means the optional clear backup is disabled; failed futures must cancel the clear. */
    public static CompletableFuture<Long> beforeClear(ServerPlayer player) {
        if (!EssentialsConfig.SNAPSHOTS_ENABLED.get() || !EssentialsConfig.SNAPSHOT_CLEAR.get()) return null;
        if (active == null || active.server != player.getServer()) return CompletableFuture.failedFuture(new IllegalStateException("Snapshot storage unavailable"));
        return active.saveSafety(player, "before_clearinventory");
    }
    void schedule(ServerPlayer player, long now) { due.put(player.getUUID(), now); }
    void tick(long now) {
        if (store == null) return;
        deathCaptures.values().removeIf(deadline -> deadline < now);
        previews.values().removeIf(p -> p.expires() < now);
        if (now >= nextPurge) { nextPurge = now + TimeUnit.HOURS.toNanos(1); store.purge(System.currentTimeMillis()); }
        // At most one automatic inventory capture per tick, even when many players join together.
        for (var entry : due.entrySet()) {
            if (entry.getValue() > now || captures.contains(entry.getKey()) || applying.contains(entry.getKey())) continue;
            var player = server.getPlayerList().getPlayer(entry.getKey());
            entry.setValue(now + INTERVAL);
            if (player == null || !player.isAlive()) continue;
            var database = store; var owner = server; captures.add(player.getUUID());
            try {
                var data = capture(player);
                database.save(player.getUUID(), player.getGameProfile().getName(), data, "periodic", System.currentTimeMillis(), false)
                        .whenComplete((id, failure) -> owner.execute(() -> { if (store == database) { captures.remove(player.getUUID()); if (failure != null) captureFailures++; } }));
            } catch (Exception failure) {
                captures.remove(player.getUUID()); captureFailures++;
                com.mojang.logging.LogUtils.getLogger().error("Cannot capture inventory snapshot for {}", player.getUUID(), failure);
            }
            break;
        }
    }
    private CompoundTag capture(ServerPlayer player) throws ReflectiveOperationException {
        long start = System.nanoTime();
        try { return SnapshotInventory.capture(player); }
        finally { lastCaptureMs = (System.nanoTime() - start) / 1_000_000.0; maxCaptureMs = Math.max(maxCaptureMs, lastCaptureMs); }
    }
    private boolean has(CommandSourceStack source, String node) { return enabled() && permissions.has(source, node); }
    private boolean live(ServerPlayer player) { return server != null && server.getPlayerList().getPlayer(player.getUUID()) == player; }
    private void require(CommandSourceStack source, String node) throws CommandSyntaxException {
        if (!has(source, VIEW) || !has(source, node)) throw denied("You do not have permission to do that.");
        if (store == null) throw denied("Snapshot storage is unavailable.");
    }
    private static CommandSyntaxException denied(String message) { return new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(Component.literal(message)).create(); }
    @Override public void registerCommands(RegisterCommandsEvent event) {
        var root = Commands.literal("snapshots").requires(s -> has(s, VIEW))
                .executes(c -> { require(c.getSource(), VIEW); send(c.getSource(), notice("CRIME", "/snapshots list <player|UUID> [daysAgo] [page] • view <id> [page] • restore <id> • copy <id> • confirm <token> • cancel • status")); return 1; });
        root.then(Commands.literal("status").executes(c -> {
            require(c.getSource(), VIEW); send(c.getSource(), notice("CRIME", store.status() + String.format(java.util.Locale.ROOT, "; capture last/max=%.2f/%.2f ms; capture failures=%d; interval=15 minutes; retention=90 days", lastCaptureMs, maxCaptureMs, captureFailures))); return 1;
        }));
        var player = Commands.argument("player", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(c.getSource().getServer().getPlayerNames(), b))
                .executes(c -> list(c.getSource(), StringArgumentType.getString(c, "player"), -1, 1));
        player.then(Commands.argument("daysAgo", IntegerArgumentType.integer(0, 89))
                .executes(c -> list(c.getSource(), StringArgumentType.getString(c, "player"), IntegerArgumentType.getInteger(c, "daysAgo"), 1))
                .then(Commands.argument("page", IntegerArgumentType.integer(1, 1000000))
                        .executes(c -> list(c.getSource(), StringArgumentType.getString(c, "player"), IntegerArgumentType.getInteger(c, "daysAgo"), IntegerArgumentType.getInteger(c, "page")))));
        root.then(Commands.literal("list").then(player));
        root.then(Commands.literal("history").then(Commands.argument("player", StringArgumentType.word())
                .then(Commands.argument("page", IntegerArgumentType.integer(1, 1000000)).executes(c -> {
                    long now = System.currentTimeMillis(); String name = StringArgumentType.getString(c, "player");
                    return listRange(c.getSource(), name, name, now - SnapshotStore.RETENTION, now, IntegerArgumentType.getInteger(c, "page"), now);
                }))));
        root.then(Commands.literal("view").then(Commands.argument("id", LongArgumentType.longArg(1))
                .executes(c -> view(c.getSource(), LongArgumentType.getLong(c, "id"), 1))
                .then(Commands.argument("page", IntegerArgumentType.integer(1, 77)).executes(c -> view(c.getSource(), LongArgumentType.getLong(c, "id"), IntegerArgumentType.getInteger(c, "page"))))));
        root.then(Commands.literal("restore").requires(s -> has(s, RESTORE)).then(Commands.argument("id", LongArgumentType.longArg(1)).executes(c -> preview(c.getSource(), LongArgumentType.getLong(c, "id"), false))));
        root.then(Commands.literal("copy").requires(s -> has(s, COPY)).then(Commands.argument("id", LongArgumentType.longArg(1)).executes(c -> preview(c.getSource(), LongArgumentType.getLong(c, "id"), true))));
        root.then(Commands.literal("confirm").then(Commands.argument("token", StringArgumentType.word()).executes(c -> confirm(c.getSource(), StringArgumentType.getString(c, "token")))));
        root.then(Commands.literal("cancel").executes(c -> { require(c.getSource(), VIEW); cancel(c.getSource().getPlayerOrException().getUUID()); send(c.getSource(), notice("CRIME", "Snapshot preview and pending operation cancelled.")); return 1; }));
        event.getDispatcher().register(root);
    }
    private <T> int request(CommandSourceStack source, String node, java.util.function.Supplier<CompletableFuture<T>> query, Consumer<T> reply) throws CommandSyntaxException {
        require(source, node);
        var viewer = source.getEntity() instanceof ServerPlayer p ? p : null;
        UUID key = viewer == null ? new UUID(0, 0) : viewer.getUUID(); long now = System.nanoTime();
        if (requests.contains(key) || now < cooldown.getOrDefault(key, 0L)) throw denied("Wait for the current snapshot request, or one second between requests.");
        requests.add(key); cooldown.put(key, now + TimeUnit.SECONDS.toNanos(1));
        long epoch = generation; UUID cancellation = cancellationTokens.computeIfAbsent(key, ignored -> UUID.randomUUID());
        var database = store; var owner = server;
        query.get().whenComplete((result, failure) -> owner.execute(() -> {
            if (store != database) return;
            requests.remove(key);
            if (epoch != generation || !cancellation.equals(cancellationTokens.get(key))) return;
            if (viewer != null && !live(viewer) || !has(source, VIEW) || !has(source, node)) return;
            if (failure != null) { send(source, error("Snapshot request failed. Check storage status and the server log.")); return; }
            try { reply.accept(result); }
            catch (Exception invalid) { send(source, error("Snapshot unavailable: " + invalid.getMessage())); }
        }));
        return 1;
    }
    private int list(CommandSourceStack source, String name, int days, int page) throws CommandSyntaxException {
        long now = System.currentTimeMillis();
        long end = days < 0 ? now : now - TimeUnit.DAYS.toMillis(days);
        long start = days < 0 ? now - SnapshotStore.RETENTION : end - TimeUnit.DAYS.toMillis(1);
        // UUIDs disambiguate names; online names follow current identity.
        var online = source.getServer().getPlayerList().getPlayerByName(name);
        String identity = online == null ? name : online.getUUID().toString();
        return listRange(source, identity, name, start, end, page, now);
    }
    private int listRange(CommandSourceStack source, String identity, String label, long start, long end, int page, long now) throws CommandSyntaxException {
        return request(source, VIEW, () -> store.list(identity, start, end, page, now), rows -> {
            send(source, title("CRIME", label + " snapshots • page " + page));
            if (rows.isEmpty()) { send(source, text("No snapshots in this time window.", MUTED)); return; }
            for (var h : rows.stream().limit(8).toList()) {
                send(source, text("#" + h.id() + " • " + stamp(h.captured()) + " • " + h.reason() + " • " + h.bytes() / 1024.0 + " KiB ", TEXT)
                        .append(button("View", "/snapshots view " + h.id(), "Inspect all saved inventory/armour/offhand/Curios slots")));
                if (h.checked() != h.captured()) send(source, text("  Last checked unchanged: " + stamp(h.checked()), MUTED));
            }
            // A separate list page command preserves the rolling time filter via daysAgo.
            int days = (int)Math.max(0, TimeUnit.MILLISECONDS.toDays(now - end));
            if (end == now && start == now - SnapshotStore.RETENTION) {
                if (page > 1) send(source, button("Previous", "/snapshots history " + identity + " " + (page - 1), "Previous page"));
                if (rows.size() > 8) send(source, button("Next", "/snapshots history " + identity + " " + (page + 1), "Next page"));
            } else {
                if (page > 1) send(source, button("Previous", "/snapshots list " + identity + " " + days + " " + (page - 1), "Previous page"));
                if (rows.size() > 8) send(source, button("Next", "/snapshots list " + identity + " " + days + " " + (page + 1), "Next page"));
            }
        });
    }
    private static String stamp(long time) { return TIME.format(java.time.Instant.ofEpochMilli(time)); }
    private SnapshotStore.Snapshot present(SnapshotStore.Snapshot snapshot) {
        if (snapshot == null) throw new IllegalArgumentException("Snapshot expired or does not exist"); return snapshot;
    }
    private int view(CommandSourceStack source, long id, int page) throws CommandSyntaxException {
        var viewer = source.getPlayerOrException();
        return request(source, VIEW, () -> store.get(id, System.currentTimeMillis()), snapshot -> {
            present(snapshot);
            var contents = SnapshotInventory.decode(snapshot.data(), server.registryAccess());
            int pages = (contents.items().size() + 53) / 54;
            if (page > pages) throw new IllegalArgumentException("Page must be between 1 and " + pages);
            viewer.closeContainer(); var container = new SimpleContainer(54); int offset = (page - 1) * 54;
            for (int i = 0; i < 54 && offset + i < contents.items().size(); i++) container.setItem(i, contents.items().get(offset + i).copy());
            var opened = viewer.openMenu(new SimpleMenuProvider((menuId, inventory, owner) -> new ChestMenu(MenuType.GENERIC_9x6, menuId, inventory, container, 6) {
                @Override public boolean stillValid(Player player) { return player == viewer && live(viewer) && has(source, VIEW); }
                @Override public void clicked(int slot, int button, ClickType type, Player player) { }
                @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
            }, Component.literal(snapshot.header().name() + " snapshot #" + id + " " + page + "/" + pages)));
            if (opened.isPresent() && viewer.connection.hasChannel(InspectionLabelsPayload.TYPE)) {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(viewer, new InspectionLabelsPayload(opened.getAsInt(), contents.labels().stream().skip(offset).limit(54).map(l -> l.substring(0, Math.min(80, l.length()))).toList()));
            }
            send(source, notice("CRIME", "Read-only snapshot • " + stamp(snapshot.header().captured()) + ". Order: hotbar, inventory, boots, leggings, chestplate, helmet, offhand, Curios equipped/cosmetic."));
            if (page > 1) send(source, button("Previous", "/snapshots view " + id + " " + (page - 1), "Previous slots"));
            if (page < pages) send(source, button("Next", "/snapshots view " + id + " " + (page + 1), "More slots"));
            if (has(source, RESTORE)) send(source, button("Restore to " + snapshot.header().name(), "/snapshots restore " + id, "Preview replacement of the original player's inventory"));
            if (has(source, COPY)) send(source, button("Copy to me", "/snapshots copy " + id, "Preview replacement of your inventory with a duplicate"));
        });
    }
    private int preview(CommandSourceStack source, long id, boolean copy) throws CommandSyntaxException {
        var staff = source.getPlayerOrException();
        return request(source, copy ? COPY : RESTORE, () -> store.get(id, System.currentTimeMillis()), snapshot -> {
            present(snapshot);
            var recipient = copy ? staff : server.getPlayerList().getPlayer(snapshot.header().player());
            if (recipient == null || !recipient.isAlive()) throw new IllegalArgumentException("The recipient must be online and alive");
            if (applying.contains(recipient.getUUID())) throw new IllegalArgumentException("A snapshot operation is already running for that player");
            recipient.closeContainer();
            var contents = SnapshotInventory.decode(snapshot.data(), server.registryAccess());
            try { SnapshotInventory.validate(SnapshotInventory.entries(recipient), contents); }
            catch (ReflectiveOperationException e) { throw new IllegalArgumentException("Cannot read recipient's Curios slots", e); }
            var before = captureUnchecked(recipient); var token = UUID.randomUUID();
            previews.put(staff.getUUID(), new Preview(token, recipient, snapshot, before, copy, System.nanoTime() + TimeUnit.MINUTES.toNanos(2)));
            int changed = SnapshotInventory.differences(before, snapshot.data());
            send(source, notice("CRIME", (copy ? "COPY" : "RESTORE") + " snapshot #" + id + " (" + snapshot.header().name() + ", " + stamp(snapshot.header().captured()) + ") to " + recipient.getGameProfile().getName() + ": " + changed + " changed slots. Replaces inventory, armour, offhand and Curios. A compressed backup is saved first."));
            if (copy) send(source, text("This duplicates the snapshot's items and replaces your current contents.", AMBER));
            send(source, button("Confirm", "/snapshots confirm " + token, "Valid for two minutes; cancelled if the recipient's contents/layout change"));
        });
    }
    private CompoundTag captureUnchecked(ServerPlayer player) {
        try { return capture(player); } catch (ReflectiveOperationException e) { throw new IllegalArgumentException("Cannot read Curios slots", e); }
    }
    private int confirm(CommandSourceStack source, String token) throws CommandSyntaxException {
        var staff = source.getPlayerOrException(); var preview = previews.get(staff.getUUID());
        if (preview == null || !preview.token().toString().equals(token) || preview.expires() < System.nanoTime()) throw denied("Invalid or expired snapshot confirmation.");
        require(source, preview.copy() ? COPY : RESTORE);
        previews.remove(staff.getUUID());
        var recipient = preview.recipient();
        if (!live(recipient) || !recipient.isAlive() || applying.contains(recipient.getUUID())) throw denied("Recipient unavailable or already restoring.");
        recipient.closeContainer();
        try {
            if (!capture(recipient).equals(preview.before())) throw denied("Recipient inventory changed. Create a fresh preview.");
        } catch (ReflectiveOperationException e) { throw denied("Cannot read recipient's Curios slots."); }
        applying.add(recipient.getUUID());
        long epoch = generation; UUID cancellation = cancellationTokens.computeIfAbsent(staff.getUUID(), ignored -> UUID.randomUUID());
        var database = store; var owner = server; String action = preview.copy() ? "copy" : "restore";
        database.save(recipient.getUUID(), recipient.getGameProfile().getName(), preview.before(), "before_" + action, System.currentTimeMillis(), true)
                .thenCompose(backup -> database.action(staff.getUUID(), recipient.getUUID(), preview.snapshot().header().id(), backup, action, "intent", System.currentTimeMillis()).thenApply(ignored -> backup))
                .whenComplete((backup, failure) -> owner.execute(() -> {
                    if (store != database) return;
                    if (failure != null) { applying.remove(recipient.getUUID()); if (live(staff)) send(source, error("Backup/action logging failed. No inventory changes applied.")); return; }
                    String outcome = "cancelled";
                    try {
                        require(source, preview.copy() ? COPY : RESTORE);
                        if (epoch != generation || !cancellation.equals(cancellationTokens.get(staff.getUUID()))) throw new IllegalArgumentException("Operation cancelled or settings reloaded");
                        if (!live(staff) || !live(recipient) || !recipient.isAlive()) throw new IllegalArgumentException("Staff or recipient disconnected");
                        if (preview.expires() < System.nanoTime() || preview.snapshot().header().checked() < System.currentTimeMillis() - SnapshotStore.RETENTION) throw new IllegalArgumentException("Snapshot/preview expired");
                        recipient.closeContainer();
                        var slots = SnapshotInventory.entries(recipient);
                        if (!SnapshotInventory.capture(recipient, slots).equals(preview.before())) throw new IllegalArgumentException("Recipient inventory changed while saving the backup; preview again");
                        var contents = SnapshotInventory.decode(preview.snapshot().data(), owner.registryAccess());
                        SnapshotInventory.validate(slots, contents);
                        var originals = slots.stream().map(e -> e.get().get().copy()).toList();
                        try {
                            for (int i = 0; i < slots.size(); i++) slots.get(i).set().accept(contents.items().get(i).copy());
                            if (!SnapshotInventory.capture(recipient).equals(preview.snapshot().data())) throw new IllegalStateException("Recipient layout/content changed during restoration");
                        } catch (Exception writeFailure) {
                            outcome = "failed";
                            for (int i = 0; i < slots.size(); i++) try { slots.get(i).set().accept(originals.get(i)); }
                            catch (Exception compensation) { outcome = "compensation_failed"; com.mojang.logging.LogUtils.getLogger().error("Snapshot compensation failed for {}; backup #{}", recipient.getUUID(), backup, compensation); }
                            try {
                                if (!SnapshotInventory.capture(recipient).equals(preview.before())) {
                                    outcome = "compensation_failed";
                                    com.mojang.logging.LogUtils.getLogger().error("Snapshot compensation did not restore all contents/layout for {}; backup #{}", recipient.getUUID(), backup);
                                }
                            } catch (Exception compensation) {
                                outcome = "compensation_failed";
                                com.mojang.logging.LogUtils.getLogger().error("Cannot verify snapshot compensation for {}; backup #{}", recipient.getUUID(), backup, compensation);
                            }
                            throw writeFailure;
                        } finally { recipient.getInventory().setChanged(); recipient.inventoryMenu.broadcastChanges(); recipient.containerMenu.broadcastChanges(); }
                        outcome = "applied";
                        due.put(recipient.getUUID(), System.nanoTime());
                        send(source, notice("CRIME", "Snapshot #" + preview.snapshot().header().id() + " " + action + " applied to " + recipient.getGameProfile().getName() + ". Previous contents: backup #" + backup + "."));
                        if (recipient != staff) recipient.sendSystemMessage(notice("CRIME", "Your inventory was restored by " + staff.getGameProfile().getName() + "."));
                    } catch (Exception invalid) { if (live(staff)) send(source, error("Snapshot operation stopped: " + invalid.getMessage() + ". Backup #" + backup + ".")); }
                    finally {
                        applying.remove(recipient.getUUID());
                        database.action(staff.getUUID(), recipient.getUUID(), preview.snapshot().header().id(), backup, action, outcome, System.currentTimeMillis());
                    }
                }));
        return 1;
    }
}
