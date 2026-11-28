package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GamemodeCommandsTest {
    private final Set<String> grants = new HashSet<>();
    private final AtomicBoolean enabled = new AtomicBoolean(true);
    private CommandDispatcher<CommandSourceStack> dispatcher;
    private CommandSourceStack source;
    private ServerPlayer player;
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void setup() throws Exception {
        source = mock(CommandSourceStack.class); player = mock(ServerPlayer.class);
        when(source.getPlayerOrException()).thenReturn(player);
        when(player.getGameProfile()).thenReturn(new GameProfile(UUID.randomUUID(), "Tester"));
        var permissions = mock(PermissionService.class);
        when(permissions.has(eq(source), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        dispatcher = new CommandDispatcher<>();
        new GamemodeCommands(permissions, enabled::get).register(dispatcher);
    }
    @Test void eachAliasChangesOnlyItsPermittedMode() throws Exception {
        String[] names = {"gmc", "gms", "gmsp", "gma"};
        GameType[] modes = {GameType.CREATIVE, GameType.SURVIVAL, GameType.SPECTATOR, GameType.ADVENTURE};
        for (int i = 0; i < names.length; i++) {
            grants.clear(); grants.add(Permissions.gamemode(modes[i]));
            assertEquals(1, dispatcher.execute(names[i], source));
            verify(player).setGameMode(modes[i]);
            String other = names[(i + 1) % 4];
            assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(other, source));
        }
    }
    @Test void parsedCommandsRecheckPermissionsAndModuleSwitch() {
        grants.add(Permissions.gamemode(GameType.CREATIVE));
        var parsed = dispatcher.parse("gmc", source);
        grants.clear();
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        grants.add(Permissions.gamemode(GameType.CREATIVE)); enabled.set(false);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        verify(player, never()).setGameMode(any());
    }
    @Test void othersBranchRequiresSeparatePermissionAndOpDoesNotBypass() {
        when(source.hasPermission(4)).thenReturn(true);
        assertFalse(dispatcher.getRoot().getChild("gmc").canUse(source));
        String node = Permissions.gamemode(GameType.CREATIVE);
        grants.add(node);
        var target = dispatcher.getRoot().getChild("gmc").getChild("player");
        assertFalse(target.canUse(source));
        grants.add(Permissions.others(node)); assertTrue(target.canUse(source));
    }
}
