package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.*;

/** Bounded staff diagnostics; never substitutes a marker into saved player data. */
public final class SavedItemDiagnostics {
    private SavedItemDiagnostics() {}
    public record Issue(String slot, String itemId, String namespace, String components, String reason, String guidance) {
        public Component details() {
            return text("Slot: " + slot, TEXT).append(text("\nItem: " + itemId, CYAN))
                    .append(text("\nNamespace: " + namespace, MUTED)).append(text("\nComponents: " + components, MUTED)).append(text("\nReason: " + reason, RED))
                    .append(text("\n" + guidance, TEXT));
        }
        public ItemStack marker() {
            var marker = new ItemStack(Items.BARRIER);
            marker.set(DataComponents.CUSTOM_NAME, text("Unreadable saved item: " + itemId, RED));
            var lore=new java.util.ArrayList<Component>();
            lore.add(text("Slot: " + slot, TEXT));lore.add(text("Namespace: " + namespace, CYAN));
            for(String value:List.of("Components: "+components,"Reason: "+reason,guidance))
                for(int start=0;start<value.length();start+=72)lore.add(text(value.substring(start,Math.min(start+72,value.length())),MUTED));
            marker.set(DataComponents.LORE, new ItemLore(lore));
            return marker;
        }
    }
    public static Issue diagnose(String slot, CompoundTag item, String codecError) {
        String id = bounded(item.getString("id"), 160);
        var location = ResourceLocation.tryParse(id);
        boolean missing = location != null && !BuiltInRegistries.ITEM.containsKey(location);
        String reason = missing ? "Item is not registered on this server." : bounded(codecError, 480);
        if (reason.isBlank()) reason = "Invalid saved item data.";
        String components=bounded(String.join(", ",item.getCompound("components").getAllKeys().stream().sorted().limit(12).toList()),240);
        return new Issue(bounded(slot,160), id.isBlank() ? "(missing item ID)" : id, location == null ? "unknown" : location.getNamespace(), components.isBlank()?"none":components, reason,
                missing ? "Check the owning mod/version. Original item data is preserved; editing is disabled."
                        : "Check the named component and owning mod/version. Original data is preserved; editing is disabled.");
    }
    private static String bounded(String text, int maximum) {
        String clean = text.replaceAll("[\\p{Cntrl}\\u00a7]", " ");
        return clean.length() > maximum ? clean.substring(0, maximum) + "…" : clean;
    }
}
