package uk.co.crimecraft.crimeserveressentials.module.audit;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuditCommandsTest {
    @Test void auditRootIsHiddenWithoutExplicitPermission() {
        var permissions=mock(PermissionService.class); var source=mock(CommandSourceStack.class);
        var dispatcher=new CommandDispatcher<CommandSourceStack>(); new AuditCommands(permissions).register(dispatcher);
        assertFalse(dispatcher.getRoot().getChild("csaudit").canUse(source));
        when(permissions.has(source,"crimeserveressentials.audit.lookup")).thenReturn(true);
        assertTrue(dispatcher.getRoot().getChild("csaudit").canUse(source));
        assertFalse(dispatcher.getRoot().getChild("csaudit").getChild("rollback").canUse(source));
    }
    @Test void revokedRollbackPermissionPreventsEvenTargetSelection() throws Exception {
        var permissions=mock(PermissionService.class); var source=mock(CommandSourceStack.class);
        var dispatcher=new CommandDispatcher<CommandSourceStack>();
        when(permissions.has(source,"crimeserveressentials.audit.rollback")).thenReturn(true);
        new AuditCommands(permissions).register(dispatcher); var parsed=dispatcher.parse("csaudit rollback block",source);
        when(permissions.has(source,"crimeserveressentials.audit.rollback")).thenReturn(false);
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->dispatcher.execute(parsed));
        verify(source,never()).getPlayerOrException();
    }
    @Test void permissionRevokedAfterParsePreventsInspectorAccess() throws Exception {
        var permissions=mock(PermissionService.class); var source=mock(CommandSourceStack.class);
        var dispatcher=new CommandDispatcher<CommandSourceStack>();
        when(permissions.has(source,"crimeserveressentials.audit.inspect")).thenReturn(true);
        new AuditCommands(permissions).register(dispatcher);
        var parsed=dispatcher.parse("csaudit inspect",source);
        when(permissions.has(source,"crimeserveressentials.audit.inspect")).thenReturn(false);
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->dispatcher.execute(parsed));
        verify(source,never()).getPlayerOrException();
    }
}
