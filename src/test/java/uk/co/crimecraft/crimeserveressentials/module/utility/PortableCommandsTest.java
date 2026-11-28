package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PortableCommandsTest {
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @Test void menusRequireTheirOwnNodesAndRecheckParsedPermissions() throws Exception {
        var grants = new HashSet<String>(); var source = mock(CommandSourceStack.class); var permissions = mock(PermissionService.class);
        when(permissions.has(eq(source), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        var dispatcher = new CommandDispatcher<CommandSourceStack>(); new PortableCommands(permissions, () -> true).register(dispatcher);
        for (String name : new String[]{"anvil", "workbench", "furnace", "enderchest"}) {
            assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(name, source));
            grants.add(Permissions.PREFIX + name); var parsed = dispatcher.parse(name, source); grants.clear();
            assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        }
        verify(source, never()).getPlayerOrException();
    }
    @Test void burnChecksPermissionAliveTargetAndDuration() throws Exception {
        var source = mock(CommandSourceStack.class); var target = mock(ServerPlayer.class); var permissions = mock(PermissionService.class);
        var commands = new PortableCommands(permissions, () -> true);
        assertThrows(CommandSyntaxException.class, () -> commands.burn(source, target, 10));
        when(permissions.has(source, Permissions.BURN)).thenReturn(true);
        assertThrows(CommandSyntaxException.class, () -> commands.burn(source, target, 10));
        when(target.isAlive()).thenReturn(true); when(target.getGameProfile()).thenReturn(new GameProfile(UUID.randomUUID(), "Target"));
        assertThrows(CommandSyntaxException.class, () -> commands.burn(source, target, 301));
        commands.burn(source, target, 10); verify(target).igniteForSeconds(10);
    }
}
