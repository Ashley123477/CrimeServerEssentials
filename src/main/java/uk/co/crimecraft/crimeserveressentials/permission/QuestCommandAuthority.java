package uk.co.crimecraft.crimeserveressentials.permission;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandResultCallback;
import net.minecraft.commands.execution.ExecutionContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Authority attached only to the source of a server-defined FTB command reward. */
public final class QuestCommandAuthority {
    private static final Map<ExecutionContext<?>, Set<Ticket>> QUEUES = Collections.synchronizedMap(new IdentityHashMap<>());

    private static final class Ticket {
        final MinecraftServer server;
        final UUID player;
        boolean active = true;
        boolean queued;
        final QuestRewardClaims.Claim claim;
        Ticket(MinecraftServer server, UUID player) {
            this.server = server; this.player = player; this.claim = QuestRewardClaims.queued();
        }
        void close() {
            if (!active) return;
            active = false;
            QuestRewardClaims.closed(claim);
        }
    }

    /** Source copies made by execute/functions retain this marker and the original output behavior. */
    private record Output(CommandSource delegate, Ticket ticket) implements CommandSource {
        @Override public void sendSystemMessage(Component message) { delegate.sendSystemMessage(message); }
        @Override public boolean acceptsSuccess() { return delegate.acceptsSuccess(); }
        @Override public boolean acceptsFailure() { return delegate.acceptsFailure(); }
        @Override public boolean shouldInformAdmins() { return delegate.shouldInformAdmins(); }
        @Override public boolean alwaysAccepts() { return delegate.alwaysAccepts(); }
    }

    private QuestCommandAuthority() {}

    /** Called at FTB's actual dispatch site, after its native claim checks and source configuration. */
    public static void dispatch(CommandSourceStack source, Consumer<CommandSourceStack> command) {
        var server = source.getServer();
        if (!(source.getEntity() instanceof ServerPlayer player) || server == null || !server.isSameThread()) {
            command.accept(source);
            return;
        }
        var ticket = new Ticket(server, player.getUUID());
        var reward = source.withSource(new Output(source.source, ticket));
        if (ticket.claim != null) reward = reward.withCallback((success, result) -> {
            if (ticket.active && !success) ticket.claim.failed = true;
        }, CommandResultCallback::chain);
        var dispatched = reward;
        // Do not raise the permission level, replace the entity, or install player grants.
        try { CommandGate.withoutAuthority(() -> { command.accept(dispatched); return null; }); }
        finally { if (!ticket.queued) ticket.close(); }
    }

    public static boolean allows(CommandSourceStack source) {
        return source.source instanceof Output output && output.ticket.active
                && source.getServer() == output.ticket.server && output.ticket.server.isSameThread();
    }

    /** Expired cached sources retain their player provenance after replacement with another entity. */
    static UUID initiator(CommandSourceStack source) {
        return source.source instanceof Output output ? output.ticket.player : null;
    }

    /** Nested command dispatch may only enqueue work; keep its ticket until that queue closes. */
    public static void bind(CommandSourceStack source, ExecutionContext<?> queue) {
        if (!allows(source)) return;
        var ticket = ((Output) source.source).ticket;
        ticket.queued = true;
        QUEUES.computeIfAbsent(queue, ignored -> Collections.newSetFromMap(new IdentityHashMap<>())).add(ticket);
    }

    public static void close(ExecutionContext<?> queue) {
        var tickets = QUEUES.remove(queue);
        if (tickets == null) return;
        RuntimeException failure = null;
        for (var ticket : tickets) {
            try { ticket.close(); }
            catch (RuntimeException problem) {
                if (failure == null) failure = problem; else failure.addSuppressed(problem);
            }
        }
        if (failure != null) throw failure;
    }

    public static void enterExecutable(CommandSourceStack source) {
        if (allows(source)) {
            var claim = ((Output) source.source).ticket.claim;
            if (claim != null) claim.entered = true;
        }
    }

    public static void failed(CommandSourceStack source) {
        if (allows(source)) {
            var claim = ((Output) source.source).ticket.claim;
            if (claim != null) claim.failed = true;
        }
    }
}
