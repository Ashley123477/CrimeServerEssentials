package uk.co.crimecraft.crimeserveressentials.module;

import com.mojang.brigadier.CommandDispatcher;
import java.io.IOException;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ModuleManagerTest {
    private final PermissionService permissions = mock(PermissionService.class);
    private final EssentialsModule essentials = mock(EssentialsModule.class);
    private final EssentialsModule chat = mock(EssentialsModule.class);
    private final CommandSourceStack source = mock(CommandSourceStack.class);
    private final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
    private void register() {
        when(permissions.has(source, Permissions.RELOAD)).thenReturn(true);
        var event = mock(RegisterCommandsEvent.class);
        when(event.getDispatcher()).thenReturn(dispatcher);
        new ModuleManager(permissions, List.of(essentials, chat)).registerCommands(event);
    }
    @Test void reloadsEveryModuleEvenWhenDisabledAfterAllValidate() throws Exception {
        var essentialsCommit = mock(Runnable.class);
        var chatCommit = mock(Runnable.class);
        when(essentials.prepareReload(null)).thenReturn(essentialsCommit);
        when(chat.prepareReload(null)).thenReturn(chatCommit);
        register();
        assertEquals(1, dispatcher.execute("csessentials reload", source));
        var order = inOrder(essentials, chat, essentialsCommit, chatCommit);
        order.verify(essentials).prepareReload(null);
        order.verify(chat).prepareReload(null);
        order.verify(essentialsCommit).run();
        order.verify(chatCommit).run();
        assertNull(dispatcher.getRoot().getChild("essentials"));
        assertNull(dispatcher.getRoot().getChild("csechat"));
        assertNull(dispatcher.getRoot().getChild("cseafk"));
    }
    @Test void invalidChatSettingsDoNotApplyPreparedEssentialsSettings() throws Exception {
        var commit = mock(Runnable.class);
        when(essentials.prepareReload(null)).thenReturn(commit);
        when(chat.prepareReload(null)).thenThrow(new IOException("Invalid tags"));
        register();
        assertEquals(0, dispatcher.execute("csessentials reload", source));
        verifyNoInteractions(commit);
        verify(source).sendFailure(argThat(message -> message.getString().contains("Invalid tags")));
    }
    @Test void permissionRevocationAfterParsingPreventsAnyReload() throws Exception {
        register();
        var parsed = dispatcher.parse("csessentials reload", source);
        when(permissions.has(source, Permissions.RELOAD)).thenReturn(false);
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        verify(essentials, never()).prepareReload(any());
        verify(chat, never()).prepareReload(any());
    }
    @Test void doctorOnlyPermissionDoesNotExposeReloadAndAliasParses()throws Exception{
        register();when(permissions.has(source,Permissions.RELOAD)).thenReturn(false);
        when(permissions.has(source,Permissions.PREFIX+"doctor")).thenReturn(true);
        assertFalse(dispatcher.getRoot().getChild("csessentials").getChild("reload").canUse(source));
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->dispatcher.execute("cse reload",source));
        var parsed=dispatcher.parse("cse doctor",source);assertTrue(parsed.getExceptions().isEmpty());assertFalse(parsed.getReader().canRead());
        when(permissions.has(source,Permissions.PREFIX+"doctor")).thenReturn(false);
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->dispatcher.execute(parsed));
        verify(essentials,never()).prepareReload(any());
    }

}
