package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TimeCommandsTest {
    private final Set<String> grants = new HashSet<>();
    private final AtomicBoolean enabled = new AtomicBoolean(true);
    private final CommandSourceStack source = mock(CommandSourceStack.class);
    private final MinecraftServer server = mock(MinecraftServer.class);
    private final ServerLevel overworld = mock(ServerLevel.class), otherDimension = mock(ServerLevel.class);
    private final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();

    @BeforeEach void setup() {
        when(source.getServer()).thenReturn(server);
        when(server.getAllLevels()).thenReturn(List.of(overworld, otherDimension));
        var permissions = mock(PermissionService.class);
        when(permissions.has(eq(source), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        new TimeCommands(permissions, enabled::get).register(dispatcher);
    }

    @Test void shortcutsUseVanillaTimesAcrossAllDimensionsWithoutRequiringAPlayer() throws Exception {
        String[] names = {"day", "night", "midnight", "noon"};
        long[] times = {1000, 13000, 18000, 6000};
        for (int i = 0; i < names.length; i++) {
            grants.clear(); grants.add(Permissions.PREFIX + "time." + names[i]);
            assertEquals(1, dispatcher.execute(names[i], source));
            verify(overworld).setDayTime(times[i]); verify(otherDimension).setDayTime(times[i]);
            String another = names[(i + 1) % names.length];
            assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(another, source));
        }
        verify(source, never()).getPlayerOrException();
    }

    @Test void parsedCommandRechecksRevokedPermissionAndDisabledModuleBeforeChangingTime() {
        grants.add(Permissions.TIME_DAY); var parsed = dispatcher.parse("day", source);
        grants.clear(); assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        grants.add(Permissions.TIME_DAY); enabled.set(false);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        verifyNoInteractions(overworld, otherDimension);
    }

    @Test void opDoesNotBypassLuckPermsAndDisabledCommandsAreHidden() {
        when(source.hasPermission(4)).thenReturn(true);
        assertFalse(dispatcher.getRoot().getChild("noon").canUse(source));
        grants.add(Permissions.TIME_NOON); assertTrue(dispatcher.getRoot().getChild("noon").canUse(source));
        enabled.set(false); assertFalse(dispatcher.getRoot().getChild("noon").canUse(source));
    }
}
