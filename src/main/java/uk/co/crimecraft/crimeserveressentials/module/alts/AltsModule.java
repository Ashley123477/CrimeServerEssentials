package uk.co.crimecraft.crimeserveressentials.module.alts;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.time.Instant;
import java.util.concurrent.*;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.module.EssentialsModule;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;

public final class AltsModule implements EssentialsModule {
    private static final org.slf4j.Logger LOGGER = LogUtils.getLogger();
    private final PermissionService permissions;
    private ThreadPoolExecutor worker;
    private AltStore store;
    private AddressHasher hasher;
    private volatile AltSettings settings;
    private volatile boolean ready;
    private volatile boolean running;
    private long nextPurge;
    private long nextBusyWarning;
    public AltsModule(PermissionService permissions) { this.permissions = permissions; }
    @Override public String id() { return "alts"; }
    @Override public boolean enabled() { return EssentialsConfig.ALTS_ENABLED.get(); }
    @Override public Runnable prepareReload(MinecraftServer server) {
        var prepared = AltSettings.read(uk.co.crimecraft.crimeserveressentials.ConfigPaths.common());
        return () -> { settings = prepared; nextPurge = 0; };
    }
    @Override public void registerEvents(IEventBus bus) {
        bus.addListener((ServerAboutToStartEvent event) -> start(event.getServer()));
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (running && event.getEntity() instanceof ServerPlayer player) login(player);
        });
        bus.addListener((ServerTickEvent.Post event) -> {
            long now = System.currentTimeMillis();
            if (running && now >= nextPurge) {
                nextPurge = now + TimeUnit.HOURS.toMillis(1);
                submit(() -> { if (ready) store.purge(settings.cutoff(now)); });
            }
        });
        bus.addListener((ServerStoppingEvent event) -> stop());
    }
    private void start(MinecraftServer server) {
        if (!enabled()) return;
        settings = AltSettings.configured();
        worker = new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(1024), task -> {
            var thread = new Thread(task,"CrimeServerEssentials-alts"); thread.setDaemon(true); return thread;
        });
        running = true;
        submit(() -> {
            var directory = server.getWorldPath(LevelResource.ROOT).resolve("crimeserveressentials/alts");
            Files.createDirectories(directory);
            var key = directory.resolve("address.key");
            // Never silently replace a lost key alongside existing history.
            if (Files.exists(directory.resolve("history.sqlite")) && !Files.exists(key))
                throw new java.io.IOException("Missing alt-monitor key; restore address.key with history.sqlite");
            hasher = new AddressHasher(key);
            store = new AltStore(directory.resolve("history.sqlite"));
            store.purge(settings.cutoff(System.currentTimeMillis()));
            ready = true;
            LOGGER.info("Alt monitor ready. Matches indicate shared addresses; staff must review them.");
        });
    }
    @FunctionalInterface private interface Work { void run() throws Exception; }
    private boolean submit(Work work) {
        if (worker == null || worker.isShutdown()) return false;
        try {
            worker.execute(() -> {
                try { work.run(); }
                catch (Exception failure) {
                    // SQL exception text can contain bound data; keep address tokens and review notes out of logs.
                    LOGGER.error("Alt monitor operation failed ({}). Check the database/key files and available disk space.", failure.getClass().getSimpleName());
                }
            });
            return true;
        } catch (RejectedExecutionException busy) {
            long now = System.currentTimeMillis();
            if (now >= nextBusyWarning) {
                nextBusyWarning = now + 60000;
                LOGGER.warn("Alt monitor queue full; a request was skipped.");
            }
            return false;
        }
    }
    private void login(ServerPlayer player) {
        var socket = player.connection.getConnection().getRemoteAddress();
        if (!(socket instanceof InetSocketAddress inet) || inet.getAddress() == null) {
            LOGGER.warn("Alt monitor skipped a login: real connection address unavailable."); return;
        }
        var address = inet.getAddress();
        var uuid = player.getUUID();
        var name = player.getGameProfile().getName();
        var server = player.getServer();
        long now = System.currentTimeMillis();
        submit(() -> {
            if (!ready) return;
            var matches = store.login(uuid,name,hasher.hash(address),now,settings);
            for (var match : matches)
                LOGGER.info("Possible alt: {} ({}) shares a recorded connection address with {} ({}); review status={}",name,uuid,match.name(),match.uuid(),match.status());
            if (!matches.isEmpty()) server.execute(() -> {
                if (!running) return;
                // One compact notification, even when a shared address has many accounts.
                String names = matches.stream().limit(3).map(AltStore.Match::name).collect(java.util.stream.Collectors.joining(", "));
                var message = Component.literal("[Alts] Possible alt: " + name + " shares an address with " + names
                        + (matches.size() > 3 ? " and " + (matches.size()-3) + " others." : ".") + " ")
                        .withStyle(ChatFormatting.YELLOW)
                        .append(Component.literal("[View history]").withStyle(style -> style.withUnderlined(true)
                                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/alts " + uuid))));
                for (var staff : server.getPlayerList().getPlayers())
                    if (permissions.has(staff, Permissions.ALTS_NOTIFY)) staff.sendSystemMessage(message);
            });
        });
    }
    private void stop() {
        running = false;
        if (worker == null) return;
        // Drain every accepted operation before closing the worker-owned connection.
        worker.shutdown();
        try {
            if (!worker.awaitTermination(10,TimeUnit.SECONDS)) {
                LOGGER.warn("Alt monitor is still draining its queue during shutdown.");
                var closer = new Thread(() -> {
                    try { worker.awaitTermination(Long.MAX_VALUE,TimeUnit.NANOSECONDS); closeStore(); }
                    catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                }, "CrimeServerEssentials-alts-close");
                closer.setDaemon(true); closer.start();
            } else closeStore();
        } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
    }
    private void closeStore() {
        ready = false;
        try { if (store != null) store.close(); }
        catch (java.sql.SQLException failure) { LOGGER.error("Alt monitor database close failed."); }
    }
    @Override public void registerCommands(RegisterCommandsEvent event) {
        var target = Commands.argument("player",StringArgumentType.word())
                .executes(context -> history(context.getSource(),StringArgumentType.getString(context,"player"),1))
                .then(Commands.argument("page",IntegerArgumentType.integer(1))
                        .executes(context -> history(context.getSource(),StringArgumentType.getString(context,"player"),IntegerArgumentType.getInteger(context,"page"))));
        var review = Commands.literal("review").requires(source -> allowed(source,Permissions.ALTS_REVIEW))
                .then(Commands.argument("first",StringArgumentType.word())
                .then(Commands.argument("second",StringArgumentType.word())
                .then(Commands.argument("status",StringArgumentType.word())
                        .suggests((context,builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(java.util.List.of("possible","confirmed","household"),builder))
                .then(Commands.argument("note",StringArgumentType.greedyString()).executes(context -> {
                    var source = context.getSource();
                    var first = StringArgumentType.getString(context,"first");
                    var second = StringArgumentType.getString(context,"second");
                    var status = StringArgumentType.getString(context,"status");
                    var note = StringArgumentType.getString(context,"note");
                    String actor = source.getEntity() instanceof ServerPlayer p ? p.getUUID().toString() : "console";
                    return request(source,Permissions.ALTS_REVIEW,() -> {
                        store.review(first,second,status,note,actor,System.currentTimeMillis());
                        reply(source,Permissions.ALTS_REVIEW,Component.literal("Alt pairing marked " + status + "."),false);
                    });
                })))));
        event.getDispatcher().register(Commands.literal("alts").requires(source -> allowed(source,Permissions.ALTS_VIEW))
                .executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal("/alts <player|UUID> [page]; /alts review <player> <other> <possible|confirmed|household> <note>"),false); return 1;
                }).then(target).then(review));
    }
    private boolean allowed(CommandSourceStack source, String node) {
        return running && permissions.has(source,node)
                && (!node.equals(Permissions.ALTS_REVIEW) || permissions.has(source,Permissions.ALTS_VIEW));
    }
    private int request(CommandSourceStack source, String node, Work work) {
        if (!allowed(source,node)) { source.sendFailure(Component.literal("You do not have permission to do that.")); return 0; }
        if (!ready) { source.sendFailure(Component.literal("Alt monitor unavailable; check the server log.")); return 0; }
        boolean accepted = submit(() -> {
            if (!running) return;
            // Check permission on the server thread again immediately before the queued operation.
            boolean authorized = source.getServer().submit(() -> allowed(source,node) && connected(source)).get(5,TimeUnit.SECONDS);
            if (!authorized) return;
            try { store.purge(settings.cutoff(System.currentTimeMillis())); work.run(); }
            catch (IllegalArgumentException failure) { reply(source,node,Component.literal(failure.getMessage()),true); }
            catch (Exception failure) {
                reply(source,node,Component.literal("Alt monitor request failed; check the server log."),true);
                throw failure;
            }
        });
        if (!accepted) source.sendFailure(Component.literal("Alt monitor busy; try again shortly."));
        return accepted ? 1 : 0;
    }
    private boolean connected(CommandSourceStack source) {
        return !(source.getEntity() instanceof ServerPlayer p) || source.getServer().getPlayerList().getPlayer(p.getUUID()) == p;
    }
    private void reply(CommandSourceStack source, String node, Component message, boolean error) {
        source.getServer().execute(() -> {
            if (!allowed(source,node) || !connected(source)) return;
            if (error) source.sendFailure(message); else source.sendSuccess(() -> message,false);
        });
    }
    private int history(CommandSourceStack source, String input, int page) {
        return request(source,Permissions.ALTS_VIEW,() -> {
            var history = store.history(input,page);
            var text = Component.literal("Alt history: " + history.name() + " (" + history.uuid() + "), page " + page + "\n");
            if (history.matches().isEmpty()) text.append("No matches on this page.");
            for (var match : history.matches().stream().limit(10).toList()) {
                text.append(match.name() + " (" + match.uuid() + ") [" + match.status() + "] — last shared: " + Instant.ofEpochMilli(match.lastShared()) + " UTC");
                if (!match.note().isEmpty()) text.append("; note: " + match.note() + "; reviewed by " + match.reviewer());
                text.append("\n");
            }
            if (history.matches().size() > 10) text.append(Component.literal("[Next page]").withStyle(style -> style.withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/alts " + history.uuid() + " " + (page+1)))));
            source.getServer().execute(() -> {
                if (!allowed(source,Permissions.ALTS_VIEW) || !connected(source)) return;
                // Live online status is evaluated on the server thread.
                var online = history.matches().stream().limit(10).filter(m -> source.getServer().getPlayerList().getPlayer(m.uuid()) != null).map(AltStore.Match::name).toList();
                if (!online.isEmpty()) text.append("Online: " + String.join(", ",online));
                source.sendSuccess(() -> text,false);
            });
        });
    }
}
