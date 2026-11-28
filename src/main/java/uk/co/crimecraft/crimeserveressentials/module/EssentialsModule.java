package uk.co.crimecraft.crimeserveressentials.module;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public interface EssentialsModule {
    String id();
    boolean enabled();
    void registerCommands(RegisterCommandsEvent event);
    void registerEvents(IEventBus bus);
    /** Validate/read first; the returned action applies the prepared state on the server thread. */
    Runnable prepareReload(net.minecraft.server.MinecraftServer server) throws java.io.IOException;
}
