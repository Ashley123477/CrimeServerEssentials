package uk.co.crimecraft.crimeserveressentials.module.audit;

import com.mojang.brigadier.CommandDispatcher;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuditCancellationTest {
    private final PermissionService permissions = mock(PermissionService.class);
    private final MinecraftServer server = mock(MinecraftServer.class);
    private final PlayerList players = mock(PlayerList.class);
    private final AuditStore store = mock(AuditStore.class);
    private final AuditService audit = mock(AuditService.class);
    private final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
    private final Map<CommandSourceStack, List<Component>> messages = new HashMap<>();
    private final List<Runnable> callbacks = new ArrayList<>();
    private CommandSourceStack source;
    private boolean deferCallbacks;

    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void setup() throws Exception {
        when(permissions.has(any(CommandSourceStack.class), anyString())).thenReturn(true);
        when(server.getPlayerList()).thenReturn(players);
        doAnswer(call -> {
            Runnable callback = call.getArgument(0);
            if (deferCallbacks) callbacks.add(callback); else callback.run();
            return null;
        }).when(server).execute(any(Runnable.class));
        when(audit.store()).thenReturn(store);
        source = source(null);
        new AuditCommands(permissions).register(dispatcher);
    }
    private CommandSourceStack source(ServerPlayer player) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var result = mock(CommandSourceStack.class);
        when(result.getServer()).thenReturn(server);
        when(result.getTextName()).thenReturn(player == null ? "Console" : "Staff");
        when(result.getEntity()).thenReturn(player);
        if (player != null) when(result.getPlayerOrException()).thenReturn(player);
        messages.put(result, new ArrayList<>());
        doAnswer(call -> {
            Supplier<Component> supplier = call.getArgument(0);
            messages.get(result).add(supplier.get()); return null;
        }).when(result).sendSuccess(any(), anyBoolean());
        return result;
    }
    private ServerPlayer player() {
        var result = mock(ServerPlayer.class);
        UUID id = UUID.randomUUID();
        when(result.getUUID()).thenReturn(id);
        when(result.blockPosition()).thenReturn(BlockPos.ZERO);
        when(players.getPlayer(id)).thenReturn(result);
        return result;
    }
    private List<String> confirmations(CommandSourceStack actor) {
        return messages.get(actor).stream().map(c -> c.getStyle().getClickEvent()).filter(Objects::nonNull)
                .map(click -> click.getValue()).filter(value -> value.startsWith("/csaudit purge confirm ")).toList();
    }
    private AuditStore.PurgePreview preview(long records) { return new AuditStore.PurgePreview(1000, 20, records, 0); }

    @ParameterizedTest
    @ValueSource(strings = {"csaudit purge cancel", "csaudit cancel"})
    void cancellingAPendingPurgeDiscardsItsLatePreview(String cancel) throws Exception {
        var pending = new CompletableFuture<AuditStore.PurgePreview>();
        when(store.previewPurge(anyLong())).thenReturn(pending);
        try (var active = mockStatic(AuditService.class)) {
            active.when(AuditService::active).thenReturn(audit);
            dispatcher.execute("csaudit purge 7d", source);
            dispatcher.execute(cancel, source); messages.get(source).clear();
            pending.complete(preview(10));
            assertTrue(messages.get(source).isEmpty(), "Cancelled query must not publish a new confirmation");
            verify(store, never()).purge(any(), anyString(), anyString(), any());
        }
    }

    @Test void cancellationAlsoDiscardsAResponseAlreadyQueuedOnTheServerThread() throws Exception {
        var pending = new CompletableFuture<AuditStore.PurgePreview>();
        when(store.previewPurge(anyLong())).thenReturn(pending);
        try (var active = mockStatic(AuditService.class)) {
            active.when(AuditService::active).thenReturn(audit);
            dispatcher.execute("csaudit purge 7d", source);
            deferCallbacks = true; pending.complete(preview(10)); assertEquals(1, callbacks.size());
            dispatcher.execute("csaudit purge cancel", source); messages.get(source).clear();
            callbacks.removeFirst().run();
            assertTrue(messages.get(source).isEmpty());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"csaudit rollback chunk", "csaudit restore batch", "csaudit recover batch"})
    void generalCancelDiscardsPendingRecoveryPreviews(String command) throws Exception {
        var actor = source(player());
        var level = mock(ServerLevel.class);
        when(level.dimension()).thenReturn(Level.OVERWORLD); when(actor.getLevel()).thenReturn(level);
        var pending = new CompletableFuture<List<AuditRecord>>();
        when(store.query(any())).thenReturn(pending);
        try (var active = mockStatic(AuditService.class)) {
            active.when(AuditService::active).thenReturn(audit);
            dispatcher.execute(command, actor); verify(store).query(any());
            dispatcher.execute("csaudit cancel", actor); messages.get(actor).clear();
            pending.complete(List.of());
            assertTrue(messages.get(actor).isEmpty(), "Cancelled recovery preview must not respond");
        }
    }

    @Test void freshRequestAfterCancellationSucceedsAndIgnoresTheOldFailure() throws Exception {
        var old = new CompletableFuture<AuditStore.PurgePreview>();
        var fresh = new CompletableFuture<AuditStore.PurgePreview>();
        when(store.previewPurge(anyLong())).thenReturn(old, fresh);
        when(store.purge(any(), anyString(), anyString(), any())).thenReturn(
                CompletableFuture.completedFuture(new AuditStore.PurgeResult(true, 8, "done")));
        try (var active = mockStatic(AuditService.class)) {
            active.when(AuditService::active).thenReturn(audit);
            dispatcher.execute("csaudit purge 7d", source);
            dispatcher.execute("csaudit purge cancel", source);
            dispatcher.execute("csaudit purge 1m", source); messages.get(source).clear();
            fresh.complete(preview(8));
            var confirmation = confirmations(source); assertEquals(1, confirmation.size());
            old.completeExceptionally(new IllegalStateException("Cancelled database query failed"));
            assertEquals(confirmation, confirmations(source)); verify(source, never()).sendFailure(any());
            dispatcher.execute(confirmation.getFirst().substring(1), source);
            verify(store).purge(eq(preview(8)), eq("#console"), eq("Console"), any());
        }
    }

    @Test void cancellationDoesNotDiscardAnotherStaffMembersPendingPreview() throws Exception {
        var other = source(player());
        var first = new CompletableFuture<AuditStore.PurgePreview>();
        var second = new CompletableFuture<AuditStore.PurgePreview>();
        when(store.previewPurge(anyLong())).thenReturn(first, second);
        try (var active = mockStatic(AuditService.class)) {
            active.when(AuditService::active).thenReturn(audit);
            dispatcher.execute("csaudit purge 7d", source); dispatcher.execute("csaudit purge 7d", other);
            dispatcher.execute("csaudit cancel", source); messages.get(source).clear();
            first.complete(preview(10)); second.complete(preview(10));
            assertTrue(messages.get(source).isEmpty()); assertEquals(1, confirmations(other).size());
        }
    }

    @Test void purgeOnlyCancellationKeepsPendingRecoveryResponses() throws Exception {
        var pending = new CompletableFuture<List<AuditRecord>>();
        when(store.query(any())).thenReturn(pending);
        try (var active = mockStatic(AuditService.class)) {
            active.when(AuditService::active).thenReturn(audit);
            dispatcher.execute("csaudit restore batch", source);
            dispatcher.execute("csaudit purge cancel", source); messages.get(source).clear();
            pending.complete(List.of());
            assertTrue(messages.get(source).stream().anyMatch(c -> c.getString().contains("No eligible blocks")));
        }
    }

    @Test void previewCancellationDoesNotCancelAnAlreadyConfirmedPurge() throws Exception {
        when(store.previewPurge(anyLong())).thenReturn(CompletableFuture.completedFuture(preview(10)));
        var pending = new CompletableFuture<AuditStore.PurgeResult>();
        var authorization = new AtomicReference<Callable<Boolean>>();
        when(store.purge(any(), anyString(), anyString(), any())).thenAnswer(call -> {
            authorization.set(call.getArgument(3)); return pending;
        });
        try (var active = mockStatic(AuditService.class)) {
            active.when(AuditService::active).thenReturn(audit);
            dispatcher.execute("csaudit purge 7d", source);
            dispatcher.execute(confirmations(source).getFirst().substring(1), source);
            dispatcher.execute("csaudit purge cancel", source); dispatcher.execute("csaudit cancel", source);
            assertTrue(authorization.get().call());
            pending.complete(new AuditStore.PurgeResult(true, 10, "done"));
            assertTrue(messages.get(source).stream().anyMatch(c -> c.getString().contains("Removed 10 audit records")));
        }
    }
}
