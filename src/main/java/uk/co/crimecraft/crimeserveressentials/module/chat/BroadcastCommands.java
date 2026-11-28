package uk.co.crimecraft.crimeserveressentials.module.chat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;

public final class BroadcastCommands {
    private final ChatService service;
    private final Map<UUID, Long> last = new HashMap<>();
    public BroadcastCommands(ChatService service) { this.service = service; }
    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("broadcast").requires(source -> service.has(source, Permissions.BROADCAST))
                .then(Commands.argument("message", StringArgumentType.greedyString()).executes(context -> send(context.getSource(), StringArgumentType.getString(context, "message"), false)))
                .then(Commands.literal("screen").requires(source -> service.has(source, Permissions.BROADCAST_SCREEN))
                        .then(Commands.argument("message", StringArgumentType.greedyString()).executes(context -> send(context.getSource(), StringArgumentType.getString(context, "message"), true))))
                .then(Commands.literal("chat").then(Commands.argument("message", StringArgumentType.greedyString())
                        .executes(context -> send(context.getSource(), StringArgumentType.getString(context, "message"), false)))));
    }
    int send(CommandSourceStack source, String text, boolean screen) throws CommandSyntaxException {
        if (!service.has(source, Permissions.BROADCAST) || screen && !service.has(source, Permissions.BROADCAST_SCREEN))
            throw error("You do not have permission to do that.");
        if (text.length() > 256 || StyledText.plain(text).isBlank()) throw error("Broadcasts require 1-256 characters.");
        long now = System.nanoTime();
        if (source.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            Long previous = last.get(player.getUUID());
            if (previous != null && now - previous < 5_000_000_000L) throw error("Wait 5 seconds between broadcasts.");
            last.put(player.getUUID(), now);
        }
        var message = StyledText.parse(text, service.has(source, Permissions.CHAT_COLOR), service.has(source, Permissions.CHAT_FORMAT));
        source.getServer().getPlayerList().broadcastSystemMessage(Component.literal("[Broadcast] ").append(message), false);
        if (screen) for (var player : source.getServer().getPlayerList().getPlayers()) {
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundClearTitlesPacket(false));
            player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 60, 20));
            player.connection.send(new ClientboundSetTitleTextPacket(message));
        }
        return 1;
    }
    public void registerEvents(IEventBus bus) {
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> last.remove(event.getEntity().getUUID()));
        bus.addListener((ServerStoppedEvent event) -> last.clear());
    }
    private static CommandSyntaxException error(String text) { return new SimpleCommandExceptionType(Component.literal(text)).create(); }
}
