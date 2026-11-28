package uk.co.crimecraft.crimeserveressentials.module.chat;

import java.nio.file.Path;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ChatType;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;
import uk.co.crimecraft.crimeserveressentials.CrimeServerEssentials;
import uk.co.crimecraft.crimeserveressentials.module.EssentialsModule;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;

public final class ChatModule implements EssentialsModule {
    public static final ResourceKey<ChatType> CHAT_TYPE = ResourceKey.create(Registries.CHAT_TYPE,
            ResourceLocation.fromNamespaceAndPath(CrimeServerEssentials.MOD_ID, "essentials"));
    private static ChatService activeService;
    private final TagCatalog catalog;
    private final ChatService service;
    private final ChatCommands commands;
    private final BroadcastCommands broadcasts;
    private final CommunicationCommands communication;

    public ChatModule(PermissionService permissions) {
        Path file = uk.co.crimecraft.crimeserveressentials.ConfigPaths.tags();
        catalog = new TagCatalog(file);
        service = new ChatService(permissions, catalog, () -> EssentialsConfig.CHAT_ENABLED.get());
        commands = new ChatCommands(service);
        broadcasts = new BroadcastCommands(service);
        communication = new CommunicationCommands(service);
        activeService = service;
    }

    @Override public String id() { return "chat"; }
    @Override public boolean enabled() { return service.enabled(); }
    @Override public void registerCommands(RegisterCommandsEvent event) { commands.register(event.getDispatcher()); broadcasts.register(event.getDispatcher()); communication.register(event.getDispatcher()); }
    @Override public Runnable prepareReload(net.minecraft.server.MinecraftServer server) throws java.io.IOException {
        return catalog.prepareReload();
    }
    @Override public void registerEvents(IEventBus bus) {
        broadcasts.registerEvents(bus);
        communication.registerEvents(bus);
        bus.addListener((ServerAboutToStartEvent event) -> { if (enabled()) catalog.initialLoad(); });
        bus.addListener(EventPriority.LOWEST, false, ServerChatEvent.class, this::onChat);
    }

    private void onChat(ServerChatEvent event) {
        if (!enabled()) return;
        // Do not cancel/rebroadcast: NeoForge/vanilla keep signed content and recipient filtering.
        event.setMessage(service.message(event.getPlayer(), event.getMessage().getString()));
    }

    public static ChatType.Bound bindChat(ServerPlayer player, ChatType.Bound original) {
        var service = activeService;
        if (service == null || !service.enabled()) return original;
        return ChatType.bind(CHAT_TYPE, player.level().registryAccess(), service.header(player));
    }

    public static ChatService activeService() { return activeService; }
}
