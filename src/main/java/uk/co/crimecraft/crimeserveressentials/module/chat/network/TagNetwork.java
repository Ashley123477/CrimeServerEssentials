package uk.co.crimecraft.crimeserveressentials.module.chat.network;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import uk.co.crimecraft.crimeserveressentials.module.chat.ChatModule;
import uk.co.crimecraft.crimeserveressentials.module.chat.ChatService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;

public final class TagNetwork {
    private static final Map<UUID, TagSession> SESSIONS = new HashMap<>();
    private static final Map<UUID, Long> LAST_OPEN = new HashMap<>();
    private static final long OPEN_COOLDOWN = 1_000_000_000L;
    private TagNetwork() {}

    public static void register(IEventBus modBus, IPayloadHandler<TagSnapshotPayload> clientHandler) {
        modBus.addListener((RegisterPayloadHandlersEvent event) -> {
            var registrar = event.registrar("1").optional();
            registrar.playToClient(TagSnapshotPayload.TYPE, TagSnapshotPayload.CODEC, clientHandler);
            registrar.playToServer(TagActionPayload.TYPE, TagActionPayload.CODEC, TagNetwork::action);
        });
    }

    public static void registerServerEvents(IEventBus gameBus) {
        gameBus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            SESSIONS.remove(event.getEntity().getUUID());
            LAST_OPEN.remove(event.getEntity().getUUID());
        });
        gameBus.addListener((ServerStoppedEvent event) -> { SESSIONS.clear(); LAST_OPEN.clear(); });
    }

    public static void open(ServerPlayer player, ChatService service, String query) {
        if (!service.has(player, Permissions.TAGS)) return;
        if (!player.connection.hasChannel(TagSnapshotPayload.TYPE)) {
            player.sendSystemMessage(Component.literal("Install Crime Server Essentials on your client to open the tags screen. You can also use /tags select <id> and /tags clear."));
            return;
        }
        long now = System.nanoTime();
        if (!allowOpen(player.getUUID(), now)) return;
        var session = new TagSession(query, now);
        SESSIONS.put(player.getUUID(), session);
        PacketDistributor.sendToPlayer(player, session.snapshot(player, service, true, ""));
    }

    // Independent of GUI sessions: closing/reopening must not reset the resource limit.
    static boolean allowOpen(UUID player, long now) {
        Long previous = LAST_OPEN.get(player);
        if (previous != null && now - previous < OPEN_COOLDOWN) return false;
        LAST_OPEN.put(player, now);
        return true;
    }

    private static void action(TagActionPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        var session = SESSIONS.get(player.getUUID());
        if (session == null || !session.token().equals(payload.session())) return;
        if (payload.action().equals("close") || session.expired(System.nanoTime())) {
            SESSIONS.remove(player.getUUID());
            return;
        }
        var service = ChatModule.activeService();
        if (service == null) return;
        var response = session.handle(player, service, payload, System.nanoTime());
        if (response != null) {
            context.reply(response);
            if (!response.allowed()) SESSIONS.remove(player.getUUID());
        }
    }
}
