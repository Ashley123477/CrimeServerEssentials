package uk.co.crimecraft.crimeserveressentials.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import uk.co.crimecraft.crimeserveressentials.module.utility.InspectionLabelsPayload;

public final class InspectionLabels {
    private static InspectionLabelsPayload current;
    private InspectionLabels() {}
    public static void receive(InspectionLabelsPayload payload) { current = payload; }
    private static String hovered(AbstractContainerScreen<?> screen) {
        if (current == null || screen.getMenu().containerId != current.menu()) return null;
        var slot = screen.getSlotUnderMouse();
        return slot != null && slot.index >= 0 && slot.index < current.labels().size() ? current.labels().get(slot.index) : null;
    }
    public static void registerEvents(IEventBus bus) {
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> current = null);
        bus.addListener((ScreenEvent.Opening event) -> current = null);
        bus.addListener((ItemTooltipEvent event) -> {
            if (Minecraft.getInstance().screen instanceof AbstractContainerScreen<?> screen) {
                String label = hovered(screen);
                if (label != null) event.getToolTip().add(Component.literal("Slot: " + label).withStyle(ChatFormatting.GRAY));
            }
        });
        bus.addListener((ScreenEvent.Render.Post event) -> {
            if (event.getScreen() instanceof AbstractContainerScreen<?> screen && screen.getSlotUnderMouse() != null && screen.getSlotUnderMouse().getItem().isEmpty()) {
                String label = hovered(screen);
                if (label != null) event.getGuiGraphics().renderTooltip(Minecraft.getInstance().font, Component.literal(label), event.getMouseX(), event.getMouseY());
            }
        });
    }
}
