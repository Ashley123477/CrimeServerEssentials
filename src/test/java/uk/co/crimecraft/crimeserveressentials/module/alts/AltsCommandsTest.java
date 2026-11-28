package uk.co.crimecraft.crimeserveressentials.module.alts;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AltsCommandsTest {
    private final PermissionService permissions = mock(PermissionService.class);
    private final CommandSourceStack source = mock(CommandSourceStack.class);
    private final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
    @BeforeEach void register() throws Exception {
        var module = new AltsModule(permissions);
        // Emulate a running module without touching a real server world or opening a worker.
        var running = AltsModule.class.getDeclaredField("running");
        running.setAccessible(true); running.setBoolean(module,true);
        var event = mock(RegisterCommandsEvent.class);
        when(event.getDispatcher()).thenReturn(dispatcher);
        module.registerCommands(event);
    }
    @Test void notificationPermissionAloneCannotReadHistory() {
        when(permissions.has(source,Permissions.ALTS_NOTIFY)).thenReturn(true);
        assertThrows(CommandSyntaxException.class,() -> dispatcher.execute("alts Alice",source));
    }
    @Test void viewPermissionAloneCannotReview() {
        when(permissions.has(source,Permissions.ALTS_VIEW)).thenReturn(true);
        assertThrows(CommandSyntaxException.class,() -> dispatcher.execute("alts review Alice Bob confirmed note",source));
    }
    @Test void revokedViewPermissionAfterParsingPreventsReview() throws Exception {
        when(permissions.has(source,Permissions.ALTS_VIEW)).thenReturn(true);
        when(permissions.has(source,Permissions.ALTS_REVIEW)).thenReturn(true);
        var parsed = dispatcher.parse("alts review Alice Bob household siblings",source);
        when(permissions.has(source,Permissions.ALTS_VIEW)).thenReturn(false);
        assertEquals(0,dispatcher.execute(parsed));
        verify(source).sendFailure(argThat(message -> message.getString().contains("permission")));
    }
    @Test void revokedReviewPermissionAfterParsingPreventsWrite() throws Exception {
        when(permissions.has(source,Permissions.ALTS_VIEW)).thenReturn(true);
        when(permissions.has(source,Permissions.ALTS_REVIEW)).thenReturn(true);
        var parsed = dispatcher.parse("alts review Alice Bob confirmed note",source);
        when(permissions.has(source,Permissions.ALTS_REVIEW)).thenReturn(false);
        assertEquals(0,dispatcher.execute(parsed));
        verify(source).sendFailure(argThat(message -> message.getString().contains("permission")));
    }
    @Test void unavailableMonitorReturnsClearFailure() throws Exception {
        when(permissions.has(source,Permissions.ALTS_VIEW)).thenReturn(true);
        assertEquals(0,dispatcher.execute("alts Alice",source));
        verify(source).sendFailure(argThat(message -> message.getString().contains("unavailable")));
    }
}
