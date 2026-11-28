package uk.co.crimecraft.crimeserveressentials.module.audit;

import com.mojang.brigadier.CommandDispatcher;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Callable;
import java.util.function.Supplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.*;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuditPurgeCommandsTest {
    private static final String PURGE="crimeserveressentials.audit.purge";
    private final CommandSourceStack source=mock(CommandSourceStack.class);
    private final PermissionService permissions=mock(PermissionService.class);
    private final AuditService audit=mock(AuditService.class);
    private final AuditStore store=mock(AuditStore.class);
    private final Set<String> grants=new HashSet<>();
    private final List<Component> messages=new ArrayList<>();
    private final CommandDispatcher<CommandSourceStack> dispatcher=new CommandDispatcher<>();
    private AuditCommands commands;
    @BeforeEach void setup() {
        grants.add(PURGE);when(permissions.has(eq(source),anyString())).thenAnswer(call->grants.contains(call.getArgument(1)));
        var server=mock(MinecraftServer.class);when(source.getServer()).thenReturn(server);when(source.getTextName()).thenReturn("Console");
        doAnswer(call->{((Runnable)call.getArgument(0)).run();return null;}).when(server).execute(any(Runnable.class));
        doAnswer(call->{Supplier<Component> supplier=call.getArgument(0);messages.add(supplier.get());return null;}).when(source).sendSuccess(any(),anyBoolean());
        when(audit.store()).thenReturn(store);when(store.previewPurge(anyLong())).thenAnswer(call->CompletableFuture.completedFuture(new AuditStore.PurgePreview(call.getArgument(0),12,10,2)));
        commands=new AuditCommands(permissions);commands.register(dispatcher);
    }
    private String token() throws Exception {
        dispatcher.execute("csaudit purge 7d",source);
        return messages.stream().map(c->c.getStyle().getClickEvent()).filter(Objects::nonNull).map(click->click.getValue())
                .filter(value->value.startsWith("/csaudit purge confirm ")).findFirst().orElseThrow().substring("/csaudit purge confirm ".length());
    }
    @Test void purgePermissionIsSeparateAndParsingRechecksItBeforeStorageAccess() throws Exception {
        assertTrue(dispatcher.getRoot().getChild("csaudit").canUse(source));
        assertFalse(dispatcher.getRoot().getChild("csaudit").getChild("lookup").canUse(source));
        var parsed=dispatcher.parse("csaudit purge 7d",source);grants.clear();
        assertThrows(Exception.class,()->dispatcher.execute(parsed));verifyNoInteractions(store);
    }
    @Test void previewNeverDeletesAndConfirmUsesFrozenSelectionAndSingleUseToken() throws Exception {
        try(var active=mockStatic(AuditService.class)) {
            active.when(AuditService::active).thenReturn(audit);String token=token();
            verify(store,never()).purge(any(),anyString(),anyString(),any());
            when(store.purge(any(),anyString(),anyString(),any())).thenAnswer(call->{
                AuditStore.PurgePreview preview=call.getArgument(0);assertEquals(12,preview.maxId());assertEquals(10,preview.records());
                Callable<Boolean> authorization=call.getArgument(3);assertTrue(authorization.call());
                return CompletableFuture.completedFuture(new AuditStore.PurgeResult(true,10,"done"));
            });
            dispatcher.execute("csaudit purge confirm "+token,source);
            assertTrue(messages.stream().anyMatch(c->c.getString().contains("Removed 10 audit records")));
            assertThrows(Exception.class,()->dispatcher.execute("csaudit purge confirm "+token,source));
        }
    }
    @Test void queuedPurgeRechecksPermissionAndBlocksRecoveryUntilFinished() throws Exception {
        try(var active=mockStatic(AuditService.class)) {
            active.when(AuditService::active).thenReturn(audit);String token=token();
            var future=new CompletableFuture<AuditStore.PurgeResult>();var authorization=new java.util.concurrent.atomic.AtomicReference<Callable<Boolean>>();
            when(store.purge(any(),anyString(),anyString(),any())).thenAnswer(call->{authorization.set(call.getArgument(3));return future;});
            dispatcher.execute("csaudit purge confirm "+token,source);
            grants.add("crimeserveressentials.audit.rollback");
            assertThrows(Exception.class,()->dispatcher.execute("csaudit rollback block",source));verify(source,never()).getPlayerOrException();
            grants.remove(PURGE);assertFalse(authorization.get().call());
            future.complete(new AuditStore.PurgeResult(false,0,"revoked"));
        }
    }
    @Test void reloadAndCancelInvalidatePurgePreviews() throws Exception {
        try(var active=mockStatic(AuditService.class)) {
            active.when(AuditService::active).thenReturn(audit);String expired=token();commands.clearPreviews();
            assertThrows(Exception.class,()->dispatcher.execute("csaudit purge confirm "+expired,source));
            String cancelled=token();dispatcher.execute("csaudit purge cancel",source);
            assertThrows(Exception.class,()->dispatcher.execute("csaudit purge confirm "+cancelled,source));
            verify(store,never()).purge(any(),anyString(),anyString(),any());
        }
    }
    @Test void unsupportedCutoffsCannotReachTheDatabase() {
        for(String age:List.of("1d","30d","all","1min"))assertThrows(Exception.class,()->dispatcher.execute("csaudit purge "+age,source));
        verifyNoInteractions(store);
    }
}
