package uk.co.crimecraft.crimeserveressentials.licence;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.*;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.user.User;

/** Bounded asynchronous offline loading. Static/server contexts give the same licence online and offline. */
public final class OfflineLicencePermissions implements PlotLicences.Permissions, AutoCloseable {
    private static final int MAX_USERS = 4096, MAX_LOADING = 32;
    private static final long RETRY_MILLIS = 30_000, IDLE_MILLIS = 300_000;
    private final Supplier<LuckPerms> provider;
    private final LongSupplier clock;
    private final Map<UUID, Entry> users = new LinkedHashMap<>();
    private final AtomicInteger loading = new AtomicInteger();
    private boolean closed;
    private record Entry(CompletableFuture<User> future, long started, long[] touched) {}
    public OfflineLicencePermissions() { this(LuckPermsProvider::get, System::currentTimeMillis); }
    public OfflineLicencePermissions(Supplier<LuckPerms> provider, LongSupplier clock) { this.provider = provider; this.clock = clock; }
    @Override public boolean has(UUID id, String permission) {
        if (closed) return false;
        try {
            var api = provider.get(); var manager = api.getUserManager(); long now = clock.getAsLong();
            var entry = users.get(id);
            if (entry != null) entry.touched()[0] = now;
            // Prefer the current live object after LP reloads or a player login.
            User user = manager.getUser(id);
            if (user == null) {
                // If LP unloaded a formerly loaded user, never reuse an old retained grant.
                // A fresh load also observes changes made by a different offline-user operation.
                if (entry != null && entry.future().isDone() && !entry.future().isCompletedExceptionally()) {
                    users.remove(id); release(entry); entry = null;
                }
                if (entry != null && entry.future().isCompletedExceptionally() && now - entry.started() >= RETRY_MILLIS) {
                    users.remove(id); entry = null;
                }
                if (entry == null) {
                    prune(now);
                    if (users.size() >= MAX_USERS || loading.get() >= MAX_LOADING) return false;
                    loading.incrementAndGet();
                    CompletableFuture<User> future;
                    try { future = manager.loadUser(id); }
                    catch (RuntimeException failure) { loading.decrementAndGet(); return false; }
                    future.whenComplete((ignored, failure) -> loading.decrementAndGet());
                    entry = new Entry(future, now, new long[]{now}); users.put(id, entry);
                }
                entry.touched()[0] = now;
                if (!entry.future().isDone() || entry.future().isCompletedExceptionally()) return false;
                user = entry.future().getNow(null);
            }
            if (user == null) return false;
            // Never use player location, gamemode, OP state or temporary command-authority contexts.
            return user.getCachedData().getPermissionData(api.getContextManager().getStaticQueryOptions())
                    .checkPermission(permission).asBoolean();
        } catch (IllegalStateException | CompletionException failure) { return false; }
    }
    public void prune() { prune(clock.getAsLong()); }
    private void prune(long now) {
        var iterator = users.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next().getValue();
            if (now - entry.touched()[0] >= IDLE_MILLIS) { iterator.remove(); release(entry); }
        }
    }
    private void release(Entry entry) {
        entry.future().thenAccept(user -> {
            try { provider.get().getUserManager().cleanupUser(user); }
            catch (RuntimeException shuttingDown) { /* Best-effort cleanup if LP's scheduler already stopped. */ }
        });
    }
    public int retainedUsers() { return users.size(); }
    public int pendingLoads() { return loading.get(); }
    @Override public void close() {
        closed = true; users.values().forEach(this::release); users.clear();
    }
}
