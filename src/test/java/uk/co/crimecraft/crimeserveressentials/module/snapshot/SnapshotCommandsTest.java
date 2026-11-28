package uk.co.crimecraft.crimeserveressentials.module.snapshot;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SnapshotCommandsTest {
    @TempDir Path directory;
    private SnapshotModule module;
    private CommandDispatcher<CommandSourceStack> dispatcher;
    private CommandSourceStack source;
    private ServerPlayer staff, target;
    private MinecraftServer server;
    private RegistryAccess.Frozen registries;
    private final Set<String> grants = new HashSet<>();
    private final List<Component> messages = new ArrayList<>();
    private final BlockingQueue<Runnable> callbacks = new LinkedBlockingQueue<>();
    private long snapshot;
    private AbstractContainerMenu opened;
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void setup() throws Exception {
        registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY).freeze();
        server = mock(MinecraftServer.class); var players = mock(PlayerList.class);
        when(server.getPlayerList()).thenReturn(players); when(server.registryAccess()).thenReturn(registries);
        doAnswer(call -> { callbacks.add(call.getArgument(0)); return null; }).when(server).execute(any(Runnable.class));
        staff = player("Staff", Items.EMERALD); target = player("Calemi", Items.DIAMOND);
        when(players.getPlayer(staff.getUUID())).thenReturn(staff); when(players.getPlayer(target.getUUID())).thenReturn(target);
        source = mock(CommandSourceStack.class); when(source.getEntity()).thenReturn(staff); when(source.getPlayerOrException()).thenReturn(staff); when(source.getServer()).thenReturn(server);
        doAnswer(call -> { Supplier<Component> supplier = call.getArgument(0); messages.add(supplier.get()); return null; }).when(source).sendSuccess(any(), anyBoolean());
        var permissions = mock(PermissionService.class); when(permissions.has(eq(source), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        grants.add(SnapshotModule.VIEW); grants.add(SnapshotModule.RESTORE); grants.add(SnapshotModule.COPY);
        Path file = directory.resolve("snapshots.sqlite");
        try (var seed = new SnapshotStore(file)) { snapshot = seed.save(target.getUUID(), "Calemi", SnapshotInventory.capture(target), "periodic", System.currentTimeMillis(), false).get(); }
        module = new SnapshotModule(permissions, () -> true); module.start(server, file);
        dispatcher = new CommandDispatcher<>(); var event = mock(RegisterCommandsEvent.class); when(event.getDispatcher()).thenReturn(dispatcher); module.registerCommands(event);
        when(staff.openMenu(any())).thenAnswer(call -> {
            MenuProvider provider = call.getArgument(0); opened = provider.createMenu(1, staff.getInventory(), staff); staff.containerMenu = opened; return OptionalInt.of(1);
        });
    }
    private ServerPlayer player(String name, Item item) throws Exception {
        var p = mock(ServerPlayer.class); var id = UUID.randomUUID(); when(p.getUUID()).thenReturn(id); when(p.getGameProfile()).thenReturn(new GameProfile(id, name));
        when(p.getServer()).thenReturn(server); when(p.registryAccess()).thenReturn(registries); when(p.getInventory()).thenReturn(new Inventory(p)); when(p.getAbilities()).thenReturn(new Abilities()); when(p.isAlive()).thenReturn(true);
        var level = mock(Level.class); when(p.level()).thenReturn(level); when(level.registryAccess()).thenReturn(registries); when(level.enabledFeatures()).thenReturn(net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS);
        p.connection = mock(ServerGamePacketListenerImpl.class); p.getInventory().setItem(0, new ItemStack(item, 3));
        var menu = new InventoryMenu(p.getInventory(), false, p); var field = Player.class.getDeclaredField("inventoryMenu"); field.setAccessible(true); field.set(p, menu); p.containerMenu = menu;
        return p;
    }
    @AfterEach void stop() { if (module != null) module.stop(); }
    private void reply() throws Exception { var callback = callbacks.poll(10, TimeUnit.SECONDS); assertNotNull(callback, "Worker should deliver a server-thread callback"); callback.run(); }
    private String preview(boolean copy) throws Exception {
        dispatcher.execute("snapshots " + (copy ? "copy" : "restore") + " " + snapshot, source); reply();
        return messages.stream().map(c -> c.getStyle().getClickEvent()).filter(Objects::nonNull)
                .map(click -> click.getValue()).filter(value -> value.startsWith("/snapshots confirm ")).findFirst().orElseThrow().substring("/snapshots confirm ".length());
    }
    @Test void readOnlyViewerCannotTakeCloneDropOrShiftMoveSnapshotItems() throws Exception {
        dispatcher.execute("snapshots view " + snapshot, source); reply(); assertNotNull(opened);
        for (var type : ClickType.values()) opened.clicked(0, 0, type, staff);
        assertTrue(opened.quickMoveStack(staff, 0).isEmpty()); assertTrue(opened.getCarried().isEmpty());
        assertTrue(opened.getSlot(0).getItem().is(Items.DIAMOND)); assertTrue(staff.getInventory().getItem(0).is(Items.EMERALD));
        grants.remove(SnapshotModule.VIEW); assertFalse(opened.stillValid(staff));
    }
    @Test void copyReplacesStaffContentsAndDurablyBacksUpTheirOriginalInventory() throws Exception {
        String token = preview(true); dispatcher.execute("snapshots confirm " + token, source); reply();
        assertTrue(staff.getInventory().getItem(0).is(Items.DIAMOND)); assertTrue(target.getInventory().getItem(0).is(Items.DIAMOND));
        module.stop();
        try (var store = new SnapshotStore(directory.resolve("snapshots.sqlite"))) {
            var rows = store.list(staff.getUUID().toString(), 0, System.currentTimeMillis(), 1, System.currentTimeMillis()).get();
            assertEquals("before_copy", rows.getFirst().reason());
            var old = SnapshotInventory.decode(store.get(rows.getFirst().id(), System.currentTimeMillis()).get().data(), registries);
            assertTrue(old.items().getFirst().is(Items.EMERALD));
        }
    }
    @Test void restoreChangesOriginalPlayerAndNeverStaffInventory() throws Exception {
        target.getInventory().setItem(0, new ItemStack(Items.GOLD_INGOT)); String token = preview(false);
        dispatcher.execute("snapshots confirm " + token, source); reply();
        assertTrue(target.getInventory().getItem(0).is(Items.DIAMOND)); assertTrue(staff.getInventory().getItem(0).is(Items.EMERALD));
        assertThrows(Exception.class, () -> dispatcher.execute("snapshots confirm " + token, source), "Tokens are single use");
    }
    @Test void inventoryChangeAfterPreviewRejectsConfirmationWithoutReplacingItems() throws Exception {
        String token = preview(true); staff.getInventory().setItem(1, new ItemStack(Items.APPLE));
        assertThrows(Exception.class, () -> dispatcher.execute("snapshots confirm " + token, source));
        assertTrue(staff.getInventory().getItem(0).is(Items.EMERALD)); assertTrue(staff.getInventory().getItem(1).is(Items.APPLE));
    }
    @Test void inventoryChangeDuringBackupPreventsWrites() throws Exception {
        String token = preview(true); dispatcher.execute("snapshots confirm " + token, source);
        staff.getInventory().setItem(1, new ItemStack(Items.APPLE)); reply();
        assertTrue(staff.getInventory().getItem(0).is(Items.EMERALD)); assertTrue(staff.getInventory().getItem(1).is(Items.APPLE));
        assertTrue(messages.stream().anyMatch(c -> c.getString().contains("changed while saving")));
    }
    @Test void permissionRevocationBeforeApplyPreventsWrites() throws Exception {
        String token = preview(true); dispatcher.execute("snapshots confirm " + token, source);
        grants.remove(SnapshotModule.COPY); reply();
        assertTrue(staff.getInventory().getItem(0).is(Items.EMERALD));
    }
    @Test void failedSetterRestoresAlreadyWrittenSlotsFromTheOriginalContents() throws Exception {
        var inventory = spy(staff.getInventory()); when(staff.getInventory()).thenReturn(inventory);
        String token = preview(true);
        doThrow(new IllegalStateException("test setter failure")).doCallRealMethod().when(inventory).setItem(eq(1), any(ItemStack.class));
        dispatcher.execute("snapshots confirm " + token, source); reply();
        assertTrue(staff.getInventory().getItem(0).is(Items.EMERALD), "Slot zero must be compensated after slot one fails");
        assertTrue(staff.getInventory().getItem(1).isEmpty());
        assertTrue(messages.stream().anyMatch(c -> c.getString().contains("test setter failure")));
    }
    @Test void permissionRevocationAfterParsingOrQueryAndReloadBlockActions() throws Exception {
        var parsed = dispatcher.parse("snapshots copy " + snapshot, source); grants.remove(SnapshotModule.COPY);
        assertThrows(Exception.class, () -> dispatcher.execute(parsed));
        grants.add(SnapshotModule.COPY); dispatcher.execute("snapshots copy " + snapshot, source); grants.remove(SnapshotModule.COPY); reply();
        assertTrue(messages.isEmpty()); assertTrue(staff.getInventory().getItem(0).is(Items.EMERALD));
    }
    @Test void reloadClearsOutstandingConfirmation() throws Exception {
        String token = preview(true); module.prepareReload(server).run();
        assertThrows(Exception.class, () -> dispatcher.execute("snapshots confirm " + token, source));
    }
    @Test void cancelDuringBackupPreventsInventoryReplacementAndLogsCancellation() throws Exception {
        String token = preview(true); dispatcher.execute("snapshots confirm " + token, source);
        dispatcher.execute("snapshots cancel", source); reply();
        assertTrue(staff.getInventory().getItem(0).is(Items.EMERALD));
        module.stop();
        try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + directory.resolve("snapshots.sqlite"));
             var statement = connection.createStatement(); var rows = statement.executeQuery("SELECT outcome FROM snapshot_actions ORDER BY id")) {
            assertTrue(rows.next()); assertEquals("intent", rows.getString(1));
            assertTrue(rows.next()); assertEquals("cancelled", rows.getString(1));
        }
    }
    @Test void reloadDuringBackupPreventsInventoryReplacement() throws Exception {
        String token = preview(true); dispatcher.execute("snapshots confirm " + token, source);
        module.prepareReload(server).run(); reply();
        assertTrue(staff.getInventory().getItem(0).is(Items.EMERALD));
        assertTrue(messages.stream().anyMatch(c -> c.getString().contains("settings reloaded")));
    }
    @Test void cancelPreventsLateQueriesFromRecreatingPreviews() throws Exception {
        dispatcher.execute("snapshots copy " + snapshot, source);
        dispatcher.execute("snapshots cancel", source); reply();
        assertTrue(messages.stream().noneMatch(c -> c.getStyle().getClickEvent() != null));
    }
    @Test void reloadPreventsLateQueriesFromRecreatingPreviews() throws Exception {
        dispatcher.execute("snapshots copy " + snapshot, source); module.prepareReload(server).run(); reply();
        assertTrue(messages.stream().noneMatch(c -> c.getStyle().getClickEvent() != null));
    }
    @Test void automaticCapturesAreStaggeredAndOnlyRepeatAfterFifteenMinutes() throws Exception {
        module.schedule(staff, 0); module.schedule(target, 0);
        clearInvocations(staff, target);
        module.tick(0); reply(); verify(staff, atLeastOnce()).getInventory(); verify(target, never()).getInventory();
        clearInvocations(staff, target);
        module.tick(1); reply(); verify(target, atLeastOnce()).getInventory(); verify(staff, never()).getInventory();
        clearInvocations(staff, target);
        module.tick(TimeUnit.MINUTES.toNanos(15) - 1);
        verify(staff, never()).getInventory(); verify(target, never()).getInventory();
        staff.getInventory().setItem(1, new ItemStack(Items.APPLE));
        module.tick(TimeUnit.MINUTES.toNanos(15)); reply();
        module.tick(TimeUnit.MINUTES.toNanos(15) + 1); reply();
        module.stop();
        try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + directory.resolve("snapshots.sqlite")); var statement = connection.createStatement(); var rows = statement.executeQuery("SELECT count(*) FROM snapshots")) {
            assertTrue(rows.next()); assertEquals(3, rows.getInt(1), "Only the changed staff inventory adds another snapshot");
        }
    }
    @Test void eventBackupsKeepTheirLabelsAndDeathCooldownDoesNotSuppressClearBackup()throws Exception{
        module.captureDeath(target,1);reply();module.captureDeath(target,2);
        long clear=SnapshotModule.beforeClear(target).get(10,TimeUnit.SECONDS);reply();
        module.stop();
        try(var store=new SnapshotStore(directory.resolve("snapshots.sqlite"))){
            var rows=store.list(target.getUUID().toString(),0,System.currentTimeMillis(),1,System.currentTimeMillis()).get();
            assertEquals(3,rows.size());assertEquals("before_clearinventory",rows.getFirst().reason());assertEquals(clear,rows.getFirst().id());
            assertEquals("before_death",rows.get(1).reason());
            assertTrue(SnapshotInventory.decode(store.get(clear,System.currentTimeMillis()).get().data(),registries).items().getFirst().is(Items.DIAMOND));
        }
    }

}
