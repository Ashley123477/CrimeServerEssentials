package uk.co.crimecraft.crimeserveressentials.module.utility;

import com.mojang.authlib.GameProfile;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.GameProfileCache;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InventoryCommandsTest {
    @TempDir Path directory;
    private final Set<String> grants = new HashSet<>();
    private final AtomicReference<AbstractContainerMenu> opened = new AtomicReference<>();
    private final AtomicReference<ServerPlayer> target = new AtomicReference<>();
    private ServerPlayer viewer;
    private CommandSourceStack source;
    private InventoryCommands commands;
    private UUID targetId;
    private Path file;
    private RegistryAccess.Frozen registries;
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void setup() throws Exception {
        registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY).freeze();
        viewer = mock(ServerPlayer.class); source = mock(CommandSourceStack.class);
        var server = mock(MinecraftServer.class); var players = mock(PlayerList.class); var cache = mock(GameProfileCache.class);
        targetId = UUID.randomUUID(); file = directory.resolve(targetId + ".dat");
        when(viewer.getUUID()).thenReturn(UUID.randomUUID()); when(viewer.getInventory()).thenReturn(new Inventory(viewer));
        when(viewer.getAbilities()).thenReturn(new Abilities()); when(viewer.registryAccess()).thenReturn(registries);
        when(viewer.getServer()).thenReturn(server); var level = mock(Level.class); when(viewer.level()).thenReturn(level);
        when(level.enabledFeatures()).thenReturn(net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS);
        when(level.registryAccess()).thenReturn(registries);
        viewer.connection = mock(ServerGamePacketListenerImpl.class);
        when(source.getPlayerOrException()).thenReturn(viewer); when(source.getServer()).thenReturn(server);
        when(server.registryAccess()).thenReturn(registries); when(server.getPlayerList()).thenReturn(players); when(server.getProfileCache()).thenReturn(cache);
        when(server.getWorldPath(any())).thenReturn(directory); when(cache.get(targetId)).thenReturn(Optional.of(new GameProfile(targetId, "Target")));
        when(players.getPlayer(targetId)).thenAnswer(call -> target.get());
        var permissions = mock(PermissionService.class);
        when(permissions.has(eq(viewer), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        commands = new InventoryCommands(permissions, () -> true);
        when(viewer.openMenu(any())).thenAnswer(call -> {
            MenuProvider provider = call.getArgument(0);
            var menu = provider.createMenu(1, viewer.getInventory(), viewer); viewer.containerMenu = menu; opened.set(menu); return OptionalInt.of(1);
        });
        var data = new CompoundTag(); data.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion()); data.putString("OtherData", "untouched");
        var list = new ListTag(); var item = (CompoundTag)new ItemStack(Items.DIAMOND, 3).save(registries); item.putByte("Slot", (byte)0); list.add(item); data.put("Inventory", list); NbtIo.writeCompressed(data, file);
        grants.add(Permissions.INVSEE); grants.add(Permissions.INVSEE_OFFLINE);
    }
    @Test void unreadableOfflineItemsForceReadOnlyEvenWithEditPermission() throws Exception {
        var data = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        var missing = new CompoundTag(); missing.putByte("Slot", (byte) 1);
        missing.putString("id", "moa_decor_bath:inodoro"); missing.putInt("count", 1);
        data.getList("Inventory", Tag.TAG_COMPOUND).add(missing); NbtIo.writeCompressed(data, file);
        byte[] before = java.nio.file.Files.readAllBytes(file);
        grants.add(Permissions.INVSEE_EDIT);
        assertEquals(1, commands.open(source, targetId.toString(), "inventory", 0));
        var menu = opened.get(); assertTrue(menu.stillValid(viewer));
        assertTrue(menu.getSlot(1).getItem().is(Items.BARRIER));
        assertFalse(menu.getSlot(0).mayPickup(viewer)); assertFalse(menu.getSlot(1).mayPickup(viewer));
        assertFalse(menu.getSlot(0).mayPlace(new ItemStack(Items.STONE)));
        for (var type : ClickType.values()) {
            menu.clicked(0, 0, type, viewer); menu.clicked(1, 0, type, viewer);
        }
        assertTrue(menu.quickMoveStack(viewer, 0).isEmpty()); assertTrue(menu.quickMoveStack(viewer, 1).isEmpty());
        assertTrue(menu.getCarried().isEmpty()); assertEquals(3, menu.getSlot(0).getItem().getCount());
        menu.removed(viewer);
        assertArrayEquals(before, java.nio.file.Files.readAllBytes(file));
    }
    @Test void viewPermissionCannotTakeItemsButEditSavesEachTransaction() throws Exception {
        assertEquals(1, commands.open(source, targetId.toString(), "inventory", 0));
        var menu = opened.get(); menu.clicked(0, 0, ClickType.PICKUP, viewer);
        assertTrue(menu.getCarried().isEmpty()); assertEquals(3, menu.getSlot(0).getItem().getCount());
        grants.add(Permissions.INVSEE_EDIT); menu.clicked(0, 0, ClickType.PICKUP, viewer);
        assertEquals(3, menu.getCarried().getCount()); assertTrue(menu.getSlot(0).getItem().isEmpty());
        var saved = NbtIo.readCompressed(file, NbtAccounter.create(OfflineInventory.MAX_BYTES));
        assertTrue(saved.getList("Inventory", Tag.TAG_COMPOUND).isEmpty()); assertEquals("untouched", saved.getString("OtherData"));
        grants.remove(Permissions.INVSEE_EDIT); menu.clicked(1, 0, ClickType.PICKUP, viewer);
        assertEquals(3, menu.getCarried().getCount());
        grants.remove(Permissions.INVSEE); assertFalse(menu.stillValid(viewer));
    }
    @Test void failedCommitRestoresCursorAndDoesNotOverwriteExternalFile() throws Exception {
        grants.add(Permissions.INVSEE_EDIT); commands.open(source, targetId.toString(), "inventory", 0);
        var menu = opened.get(); menu.clicked(0, 0, ClickType.PICKUP, viewer);
        var external = NbtIo.readCompressed(file, NbtAccounter.create(OfflineInventory.MAX_BYTES)); external.putString("External", "preserve"); NbtIo.writeCompressed(external, file);
        menu.clicked(0, 0, ClickType.PICKUP, viewer);
        assertEquals(3, menu.getCarried().getCount()); assertTrue(menu.getSlot(0).getItem().isEmpty()); assertFalse(menu.stillValid(viewer));
        assertEquals(external, NbtIo.readCompressed(file, NbtAccounter.create(OfflineInventory.MAX_BYTES)));
    }
    @Test void targetJoiningInvalidatesOfflineEditorAndMissingOfflinePermissionDenies() throws Exception {
        grants.remove(Permissions.INVSEE_OFFLINE);
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class, () -> commands.open(source, targetId.toString(), "inventory", 0));
        // New service avoids consuming the opening cooldown from that denied offline request.
        var permissions = mock(PermissionService.class); when(permissions.has(eq(viewer), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        commands = new InventoryCommands(permissions, () -> true); grants.add(Permissions.INVSEE_OFFLINE); grants.add(Permissions.INVSEE_EDIT);
        commands.open(source, targetId.toString(), "inventory", 0); var menu = opened.get();
        target.set(mock(ServerPlayer.class)); assertFalse(menu.stillValid(viewer)); menu.clicked(0, 0, ClickType.PICKUP, viewer);
        assertTrue(menu.getCarried().isEmpty()); assertEquals(3, menu.getSlot(0).getItem().getCount());
    }
    @Test void offlineEditorsRejectIrreversibleDropsAndOverflowSwaps() throws Exception {
        grants.add(Permissions.INVSEE_EDIT); commands.open(source, targetId.toString(), "inventory", 0);
        var menu = opened.get();
        var external = NbtIo.readCompressed(file, NbtAccounter.create(OfflineInventory.MAX_BYTES));
        external.putString("External", "preserve"); NbtIo.writeCompressed(external, file);
        menu.clicked(0, 1, ClickType.THROW, viewer);
        menu.clicked(0, 0, ClickType.SWAP, viewer);
        assertEquals(3, menu.getSlot(0).getItem().getCount());
        menu.setCarried(new ItemStack(Items.EMERALD, 2));
        menu.clicked(-999, 0, ClickType.PICKUP, viewer);
        assertEquals(2, menu.getCarried().getCount());
        verify(viewer, never()).drop(any(ItemStack.class), anyBoolean());
        assertTrue(menu.stillValid(viewer));
        assertEquals(external, NbtIo.readCompressed(file, NbtAccounter.create(OfflineInventory.MAX_BYTES)));
    }
    @Test void onlineInventoryEditsAreLiveAndDepartingTargetClosesAccess() throws Exception {
        var player = mock(ServerPlayer.class); var inventory = new Inventory(player);
        when(player.getInventory()).thenReturn(inventory); when(player.isAlive()).thenReturn(true);
        inventory.setItem(39, new ItemStack(Items.DIAMOND_HELMET)); target.set(player); grants.add(Permissions.INVSEE_EDIT);
        commands.open(source, targetId.toString(), "inventory", 0); var menu = opened.get();
        assertTrue(menu.stillValid(viewer)); menu.clicked(39, 0, ClickType.PICKUP, viewer);
        assertTrue(inventory.getItem(39).isEmpty()); assertTrue(menu.getCarried().is(Items.DIAMOND_HELMET));
        target.set(null); assertFalse(menu.stillValid(viewer));
    }

    @Test void completionsFilterVanishedPlayersAndFollowVisibilityChanges() throws Exception {
        var hidden = mock(ServerPlayer.class); var visible = mock(ServerPlayer.class);
        when(hidden.getGameProfile()).thenReturn(new GameProfile(UUID.randomUUID(), "HiddenStaff"));
        when(visible.getGameProfile()).thenReturn(new GameProfile(UUID.randomUUID(), "Visible"));
        when(source.getEntity()).thenReturn(viewer);
        when(source.getServer().getPlayerList().getPlayers()).thenReturn(java.util.List.of(hidden, visible));
        var permissions = mock(PermissionService.class);
        when(permissions.has(eq(source), anyString())).thenReturn(true);
        var dispatcher = new com.mojang.brigadier.CommandDispatcher<CommandSourceStack>();
        new InventoryCommands(permissions, () -> true).register(dispatcher);
        try (var visibility = mockStatic(PlayerState.class)) {
            visibility.when(() -> PlayerState.hiddenFrom(hidden, viewer)).thenReturn(true);
            assertEquals(java.util.List.of("Visible"), dispatcher.getCompletionSuggestions(dispatcher.parse("invsee ", source))
                    .get().getList().stream().map(s -> s.getText()).toList());
            visibility.when(() -> PlayerState.hiddenFrom(hidden, viewer)).thenReturn(false);
            assertEquals(java.util.List.of("HiddenStaff", "Visible"), dispatcher.getCompletionSuggestions(dispatcher.parse("invsee ", source))
                    .get().getList().stream().map(s -> s.getText()).toList());
        }
    }
}
