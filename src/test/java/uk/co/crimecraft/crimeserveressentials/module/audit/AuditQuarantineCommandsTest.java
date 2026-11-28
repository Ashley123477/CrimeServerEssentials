package uk.co.crimecraft.crimeserveressentials.module.audit;

import com.mojang.brigadier.CommandDispatcher;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import org.junit.jupiter.api.*;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class AuditQuarantineCommandsTest {
    private final Set<String> grants=new HashSet<>();
    private final PermissionService permissions=mock(PermissionService.class);
    private final CommandSourceStack source=mock(CommandSourceStack.class);
    private final AuditStore store=mock(AuditStore.class);
    private final AuditService audit=mock(AuditService.class);
    private final CommandDispatcher<CommandSourceStack> dispatcher=new CommandDispatcher<>();
    private AuditCommands commands;
    @BeforeEach void setup(){
        var server=mock(MinecraftServer.class);when(source.getServer()).thenReturn(server);when(source.getTextName()).thenReturn("Console");
        doAnswer(c->{((Runnable)c.getArgument(0)).run();return null;}).when(server).execute(any(Runnable.class));
        when(permissions.has(eq(source),anyString())).thenAnswer(c->grants.contains(c.getArgument(1)));when(audit.store()).thenReturn(store);
        commands=new AuditCommands(permissions);commands.register(dispatcher);
    }
    @Test void viewDoesNotGrantExportAcknowledgementOrNormalLookup(){
        grants.add(AuditQuarantineCommands.VIEW);var root=dispatcher.getRoot().getChild("csaudit");assertTrue(root.canUse(source));
        assertFalse(root.getChild("lookup").canUse(source));assertFalse(root.getChild("quarantine").getChild("export").canUse(source));assertFalse(root.getChild("quarantine").getChild("acknowledge").canUse(source));
    }
    @Test void revocationAfterParsingStopsExportBeforeStorageAccess() throws Exception {
        grants.addAll(List.of(AuditQuarantineCommands.VIEW,AuditQuarantineCommands.EXPORT));var parsed=dispatcher.parse("csaudit quarantine export 1",source);grants.clear();
        assertThrows(Exception.class,()->dispatcher.execute(parsed));verifyNoInteractions(store);
    }
    @Test void queuedAcknowledgementRechecksPermissionsAndReload() throws Exception {
        grants.addAll(List.of(AuditQuarantineCommands.VIEW,AuditQuarantineCommands.ACK));var authorized=new AtomicReference<Callable<Boolean>>();var future=new CompletableFuture<Boolean>();
        when(store.acknowledgeQuarantine(anyLong(),anyString(),anyString(),any())).thenAnswer(c->{authorized.set(c.getArgument(3));return future;});
        try(var active=mockStatic(AuditService.class)) {
            active.when(AuditService::active).thenReturn(audit);dispatcher.execute("csaudit quarantine acknowledge 1 reviewed",source);assertTrue(authorized.get().call());
            grants.remove(AuditQuarantineCommands.ACK);assertFalse(authorized.get().call());grants.add(AuditQuarantineCommands.ACK);
            commands.clearPreviews();assertFalse(authorized.get().call());future.complete(false);
        }
    }
    @Test void viewRevocationAlsoStopsQueuedExport() throws Exception {
        grants.addAll(List.of(AuditQuarantineCommands.VIEW,AuditQuarantineCommands.EXPORT));var authorized=new AtomicReference<Callable<Boolean>>();var future=new CompletableFuture<AuditStore.QuarantineExport>();
        when(store.exportQuarantine(anyLong(),any())).thenAnswer(c->{authorized.set(c.getArgument(1));return future;});
        try(var active=mockStatic(AuditService.class)) {
            active.when(AuditService::active).thenReturn(audit);dispatcher.execute("csaudit quarantine export 1",source);grants.remove(AuditQuarantineCommands.VIEW);assertFalse(authorized.get().call());future.completeExceptionally(new SecurityException());
        }
    }
}
