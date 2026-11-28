package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.*;

public final class InventoryCommands {
    private final PermissionService permissions;
    private final BooleanSupplier enabled;
    private final Map<UUID, UUID> locks = new HashMap<>();
    private final Map<UUID, Long> lastOpen = new HashMap<>();
    public InventoryCommands(PermissionService permissions, BooleanSupplier enabled) { this.permissions = permissions; this.enabled = enabled; }
    private boolean has(ServerPlayer player, String node) { return enabled.getAsBoolean() && permissions.has(player, node); }
    private boolean has(CommandSourceStack source, String node) { return enabled.getAsBoolean() && permissions.has(source, node); }
    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var invsee = Commands.literal("invsee").requires(source -> has(source, Permissions.INVSEE));
        var target = Commands.argument("player", StringArgumentType.word())
                .suggests((context, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                        context.getSource().getServer().getPlayerList().getPlayers().stream()
                                .filter(player -> !PlayerState.hiddenFrom(player, context.getSource().getEntity()))
                                .map(player -> player.getGameProfile().getName()), builder))
                .executes(context -> open(context.getSource(), StringArgumentType.getString(context, "player"), "inventory", 0));
        target.then(Commands.literal("curios").requires(source -> has(source, Permissions.INVSEE_CURIOS))
                .executes(context -> open(context.getSource(), StringArgumentType.getString(context, "player"), "curios", 0))
                .then(Commands.argument("page", IntegerArgumentType.integer(1, 76))
                        .executes(context -> open(context.getSource(), StringArgumentType.getString(context, "player"), "curios", IntegerArgumentType.getInteger(context, "page") - 1))));
        dispatcher.register(invsee.then(target));
        dispatcher.register(Commands.literal("enderchest").requires(source -> has(source, Permissions.ENDERCHEST))
                .then(Commands.argument("player", StringArgumentType.word()).requires(source -> has(source, Permissions.others(Permissions.ENDERCHEST)))
                        .executes(context -> open(context.getSource(), StringArgumentType.getString(context, "player"), "enderchest", 0))));
    }
    int open(CommandSourceStack source, String name, String section, int page) throws CommandSyntaxException {
        var viewer = source.getPlayerOrException();
        boolean ender = section.equals("enderchest");
        String base = ender ? Permissions.ENDERCHEST : Permissions.INVSEE;
        if (!has(viewer, base) || ender && !has(viewer, Permissions.others(base)) || section.equals("curios") && !has(viewer, Permissions.INVSEE_CURIOS)) throw error("You do not have permission to inspect that inventory.");
        long now = System.nanoTime();
        Long previous = lastOpen.get(viewer.getUUID());
        if (previous != null && now - previous < 1_000_000_000L) throw error("Wait 1 second between inventory inspections.");
        lastOpen.put(viewer.getUUID(), now);
        var server = source.getServer();
        var profile = resolve(server, name);
        if (profile.getId().equals(viewer.getUUID())) throw error(ender ? "Use /enderchest without a target for your own chest." : "Use your normal inventory for your own items.");
        var online = server.getPlayerList().getPlayer(profile.getId());
        boolean offline = online == null;
        String offlineNode = ender ? Permissions.ENDERCHEST_OFFLINE : Permissions.INVSEE_OFFLINE;
        if (offline && !has(viewer, offlineNode)) throw error("You do not have permission to inspect offline players.");
        // One offline editor at a time; close any old editor before acquiring its replacement.
        viewer.closeContainer();
        UUID token = UUID.randomUUID();
        if (offline && locks.putIfAbsent(profile.getId(), token) != null) throw error("That offline player is already being inspected.");
        try {
            var saved = offline ? new OfflineInventory(server.getWorldPath(LevelResource.PLAYER_DATA_DIR), profile.getId()) : null;
            List<InspectedInventory.Entry> entries = offline ? InspectedInventory.offline(saved.data(), section, server.registryAccess()) : InspectedInventory.online(online, section);
            if (entries.isEmpty()) throw new java.io.IOException("No Curios slots found for that player.");
            if (page < 0 || page >= (entries.size() + 53) / 54) throw new java.io.IOException("That inventory page does not exist.");
            var container = new InspectedInventory(entries, page);
            String title = profile.getName() + " | " + section + " " + (page + 1) + "/" + ((entries.size() + 53) / 54);
            var result = viewer.openMenu(new SimpleMenuProvider((id, inventory, owner) -> new ChestMenu(MenuType.GENERIC_9x6, id, inventory, container, 6) {
                private boolean released;
                private boolean failed;
                private boolean permitted() { return has(viewer, base) && (!ender || has(viewer, Permissions.others(base)))
                        && (!section.equals("curios") || has(viewer, Permissions.INVSEE_CURIOS)) && (!offline || has(viewer, offlineNode)); }
                private boolean editable() { return container.writable() && permitted() && has(viewer, ender ? Permissions.ENDERCHEST_EDIT : Permissions.INVSEE_EDIT); }
                { for (int i = 0; i < 54; i++) {
                    final int index = i;
                    var original = slots.get(i);
                    var slot = new Slot(container, i, original.x, original.y) {
                        @Override public boolean mayPlace(ItemStack stack) { return editable() && container.canPlaceItem(index, stack); }
                        @Override public boolean mayPickup(Player player) { return editable() && ((InspectedInventory) container).present(index); }
                    }; slot.index = i; slots.set(i, slot);
                } }
                @Override public boolean stillValid(Player player) { return !failed && player == viewer && permitted() && container.valid()
                        && (offline ? server.getPlayerList().getPlayer(profile.getId()) == null && token.equals(locks.get(profile.getId()))
                        : server.getPlayerList().getPlayer(profile.getId()) == online && online.isAlive()); }
                @Override public void clicked(int slot, int button, ClickType type, Player player) {
                    if (!stillValid(player) || !editable()) return;
                    // World drops cannot be rolled back when an offline file commit fails.
                    // Number-key swaps can also drop an overflow stack from a full inventory.
                    if (offline && (type == ClickType.THROW || type == ClickType.SWAP
                            || type == ClickType.PICKUP && slot == -999)) return;
                    if (!offline) { super.clicked(slot, button, type, player); container.saveMutatedStacks(); return; }
                    var items = new ItemStack[54];
                    for (int i = 0; i < 54; i++) items[i] = container.getItem(i).copy();
                    var inventoryBefore = viewer.getInventory().save(new ListTag());
                    var carried = getCarried().copy();
                    super.clicked(slot, button, type, player);
                    container.saveMutatedStacks();
                    boolean changed = false;
                    for (int i = 0; i < 54; i++) if (!ItemStack.matches(items[i], container.getItem(i))) { changed = true; break; }
                    if (!changed) return;
                    try { saved.commit(); }
                    catch (java.io.IOException failure) {
                        for (int i = 0; i < 54; i++) container.setItem(i, items[i]);
                        viewer.getInventory().load(inventoryBefore); setCarried(carried);
                        failed = true;
                        viewer.sendSystemMessage(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.error("Offline edit failed: " + failure.getMessage()));
                        viewer.closeContainer();
                    }
                }
                @Override public ItemStack quickMoveStack(Player player, int index) { return stillValid(player) && editable() ? super.quickMoveStack(player, index) : ItemStack.EMPTY; }
                @Override public void removed(Player player) {
                    super.removed(player);
                    if (!released) { released = true; if (offline) locks.remove(profile.getId(), token); }
                }
            }, Component.literal(title)));
            if (result.isEmpty() && offline) locks.remove(profile.getId(), token);
            if (result.isPresent()) {
                boolean edit = container.writable() && has(viewer, ender ? Permissions.ENDERCHEST_EDIT : Permissions.INVSEE_EDIT);
                viewer.sendSystemMessage(notice("CRIME",!container.writable()
                        ? "Inventory opened read-only: unreadable saved items are marked with barriers. Original data is preserved. Restore the missing mod or resolve its item component errors before editing."
                        : edit ? "Inventory editor opened. Changes are applied immediately." : "Inventory opened read-only. An edit permission is required to change items."));
                var issues=entries.stream().map(InspectedInventory.Entry::issue).filter(java.util.Objects::nonNull).toList();
                if(!issues.isEmpty()) {
                    viewer.sendSystemMessage(title("CRIME",issues.size()+" unreadable saved item(s) • "+section));
                    for(var issue:issues.stream().limit(5).toList())viewer.sendSystemMessage(text(issue.slot()+" • "+issue.itemId(),CYAN)
                            .withStyle(style->style.withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,issue.details()))));
                    viewer.sendSystemMessage(text("Hover a listed item or barrier for the decoder reason and guidance. Original data is preserved.",MUTED));
                }
                if (viewer.connection.hasChannel(InspectionLabelsPayload.TYPE)) {
                    var labels = entries.stream().skip((long) page * 54).limit(54).map(entry -> {
                        String label = entry.label(); return label.substring(0, Math.min(80, label.length()));
                    }).toList();
                    net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(viewer, new InspectionLabelsPayload(result.getAsInt(), labels));
                } else viewer.sendSystemMessage(notice("CRIME","Slot order: hotbar, main inventory, boots, leggings, chestplate, helmet, offhand; Curios sorted by type, equipped then cosmetic. Empty padding slots cannot hold items."));
            }
            return result.isPresent() ? 1 : 0;
        } catch (java.io.IOException | ReflectiveOperationException | RuntimeException failure) {
            if (offline) locks.remove(profile.getId(), token);
            throw error("Cannot inspect inventory: " + failure.getMessage());
        }
    }
    private GameProfile resolve(MinecraftServer server, String name) throws CommandSyntaxException {
        var online = server.getPlayerList().getPlayerByName(name);
        if (online != null) return online.getGameProfile();
        try {
            UUID id = UUID.fromString(name);
            return server.getProfileCache().get(id).orElse(new GameProfile(id, id.toString()));
        } catch (IllegalArgumentException ignored) { }
        var indexed=SavedPlayerIndex.find(server,name);if(indexed.isPresent())return indexed.get();
        if(SavedPlayerIndex.ambiguous(server,name))throw error("Multiple saved players share that name; use their UUID.");
        // Cached names only: never block the server tick on a Mojang profile lookup.
        var cache = server.getServerDirectory().resolve("usercache.json");
        try {
            if (java.nio.file.Files.size(cache) > 4 * 1024 * 1024) throw new java.io.IOException("Profile cache too large");
            try (var reader = java.nio.file.Files.newBufferedReader(cache)) {
                for (var entry : com.google.gson.JsonParser.parseReader(reader).getAsJsonArray()) {
                    var profile = entry.getAsJsonObject();
                    if (profile.get("name").getAsString().equalsIgnoreCase(name))
                        return new GameProfile(UUID.fromString(profile.get("uuid").getAsString()), profile.get("name").getAsString());
                }
            }
        } catch (java.io.IOException | RuntimeException invalid) { /* UUID lookup remains available. */ }
        throw error("Unknown saved player; use their UUID.");
    }
    public void registerEvents(IEventBus bus) {
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer target && locks.containsKey(target.getUUID()))
                for (var viewer : List.copyOf(target.getServer().getPlayerList().getPlayers()))
                    if (viewer != target && !viewer.containerMenu.stillValid(viewer)) viewer.closeContainer();
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> { if (event.getEntity() instanceof ServerPlayer viewer) viewer.closeContainer(); lastOpen.remove(event.getEntity().getUUID()); });
        bus.addListener((ServerStoppedEvent event) -> { locks.clear(); lastOpen.clear(); });
    }
    private static CommandSyntaxException error(String message) { return new SimpleCommandExceptionType(uk.co.crimecraft.crimeserveressentials.presentation.ServerMessages.error(message)).create(); }
}
