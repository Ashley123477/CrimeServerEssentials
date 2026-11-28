package uk.co.crimecraft.crimeserveressentials.client;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import uk.co.crimecraft.crimeserveressentials.module.chat.StyledText;
import uk.co.crimecraft.crimeserveressentials.module.essentials.NameplatePayload;

public final class Nameplates {
    private static final Map<UUID, NameplatePayload> VALUES = new HashMap<>();
    private Nameplates() {}
    public static void receive(NameplatePayload value) {
        if (value.prefix().isEmpty() && !value.afk()) VALUES.remove(value.player());
        else VALUES.put(value.player(), value);
    }
    public static void registerEvents(IEventBus bus) {
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> VALUES.clear());
        bus.addListener((RenderNameTagEvent event) -> {
            if (!(event.getEntity() instanceof Player)) return;
            var value = VALUES.get(event.getEntity().getUUID());
            if (value == null) return;
            var label = Component.empty();
            if (value.afk()) label.append(Component.literal("[AFK] ").withStyle(ChatFormatting.GRAY));
            if (!value.prefix().isEmpty()) label.append(StyledText.parse(value.prefix(), true, true)).append(" ");
            label.append(event.getContent());
            event.setContent(label);
            // Preserve vanilla/team visibility rules rather than forcing a hidden name to render.
        });
    }
}
