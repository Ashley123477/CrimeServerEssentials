package uk.co.crimecraft.crimeserveressentials.module.chat;

import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BroadcastCommandsTest {
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @Test void broadcastPermissionDoesNotGrantColorsOrScreenAndSpamIsBlocked() throws Exception {
        var service = mock(ChatService.class); var source = mock(CommandSourceStack.class); var player = mock(ServerPlayer.class);
        var server = mock(MinecraftServer.class); var players = mock(PlayerList.class);
        when(source.getServer()).thenReturn(server); when(server.getPlayerList()).thenReturn(players);
        when(source.getEntity()).thenReturn(player); when(player.getUUID()).thenReturn(UUID.randomUUID());
        var commands = new BroadcastCommands(service);
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class, () -> commands.send(source, "Hello", false));
        when(service.has(source, Permissions.BROADCAST)).thenReturn(true);
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class, () -> commands.send(source, "Hello", true));
        commands.send(source, "&cHello", false);
        var message = ArgumentCaptor.forClass(Component.class); verify(players).broadcastSystemMessage(message.capture(), eq(false));
        assertEquals("[Broadcast] Hello", message.getValue().getString());
        assertNull(message.getValue().getSiblings().getFirst().getSiblings().getFirst().getStyle().getColor());
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class, () -> commands.send(source, "Again", false));
    }
}
