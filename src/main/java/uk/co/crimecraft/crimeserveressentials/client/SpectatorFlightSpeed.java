package uk.co.crimecraft.crimeserveressentials.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import uk.co.crimecraft.crimeserveressentials.module.utility.FlightSpeedPayload;

/** Protect commanded speeds without changing vanilla spectator speed or menu controls. */
public final class SpectatorFlightSpeed {
    private static ClientPacketListener owner;

    private SpectatorFlightSpeed() {}

    public static void receive(FlightSpeedPayload payload) {
        owner = payload.commanded() ? Minecraft.getInstance().getConnection() : null;
    }

    public static void registerEvents(IEventBus bus) {
        bus.addListener(SpectatorFlightSpeed::scroll);
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> owner = null);
    }

    private static void scroll(InputEvent.MouseScrollingEvent event) {
        var minecraft = Minecraft.getInstance();
        if (owner != null && owner == minecraft.getConnection() && minecraft.player != null
                && minecraft.player.isSpectator() && !minecraft.gui.getSpectatorGui().isMenuActive()) {
            event.setCanceled(true);
        }
    }
}
