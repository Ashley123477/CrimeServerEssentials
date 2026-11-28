package uk.co.crimecraft.crimeserveressentials.licence;

import com.google.gson.JsonParser;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import uk.co.crimecraft.crimeserveressentials.api.licence.LicenceApi;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;

class LicenceHooksTest {
    private ServerLevel level;
    private final UUID owner = UUID.randomUUID();
    private boolean grant;
    private PlotLicences service;
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void setup() {
        level = mock(ServerLevel.class); var server = mock(MinecraftServer.class);
        when(level.getServer()).thenReturn(server); when(server.isSameThread()).thenReturn(true);
        service = new PlotLicences(LicenceSettings.parse(JsonParser.parseString("""
          {"schema":1,"enabled":true,"licences":{"p":"test.production"},"rules":[
            {"id":"furnace","adapter":"crimeserveressentials:block_entity_tick","licence":"p","machines":["minecraft:furnace"]},
            {"id":"item","adapter":"crimeserveressentials:item_use","licence":"p","inputs":["minecraft:diamond"]}
          ]}
          """).getAsJsonObject()), (world,pos) -> Optional.of(new PlotLicences.Territory("plot", Set.of(owner))), (id,node) -> grant);
        LicenceApi.install(service::check, service.activeAdapters(), service::mayApply);
    }
    @AfterEach void cleanup() { LicenceApi.install(null, Set.of(), (adapter,machine) -> false); }
    @Test void wholeMachineGateDoesNotFreezeUnmatchedOrClientMachines() {
        var block = mock(BlockEntity.class); when(block.getLevel()).thenReturn(level); when(block.getBlockPos()).thenReturn(BlockPos.ZERO);
        when(block.getBlockState()).thenReturn(Blocks.FURNACE.defaultBlockState()); assertFalse(LicenceHooks.blockTick(block));
        when(block.getBlockState()).thenReturn(Blocks.CHEST.defaultBlockState()); assertTrue(LicenceHooks.blockTick(block));
        when(block.getBlockState()).thenReturn(Blocks.FURNACE.defaultBlockState()); grant=true; service.invalidate(); assertTrue(LicenceHooks.blockTick(block));
        when(block.getLevel()).thenReturn(null); assertTrue(LicenceHooks.blockTick(block));
    }
    @Test void rightClickAdapterCancelsAllFourServerInteractionRoutesUntilPlotQualifies() {
        var bus=BusBuilder.builder().build(); new LicenceModule(mock(PermissionService.class)).registerEvents(bus);
        var player=mock(ServerPlayer.class);
        for (var type:List.of(PlayerInteractEvent.RightClickItem.class, PlayerInteractEvent.RightClickBlock.class,
                PlayerInteractEvent.EntityInteract.class, PlayerInteractEvent.EntityInteractSpecific.class)) {
            var event=mock(type); when(event.getLevel()).thenReturn(level); when(event.getPos()).thenReturn(BlockPos.ZERO);
            when(event.getItemStack()).thenReturn(new ItemStack(Items.DIAMOND)); when(event.getEntity()).thenReturn(player);
            when(level.getBlockState(BlockPos.ZERO)).thenReturn(Blocks.STONE.defaultBlockState());
            bus.post(event); verify(event).setCanceled(true);
        }
        grant=true; service.invalidate();
        var event=mock(PlayerInteractEvent.RightClickItem.class); when(event.getLevel()).thenReturn(level); when(event.getPos()).thenReturn(BlockPos.ZERO);
        when(event.getItemStack()).thenReturn(new ItemStack(Items.DIAMOND)); when(event.getEntity()).thenReturn(player);
        bus.post(event); verify(event, never()).setCanceled(true);
    }
    @Test void noDedicatedRuntimeLeavesWholeMachineHooksInactiveAndExplicitApiCallsDeny() {
        cleanup();
        var block=mock(BlockEntity.class); assertTrue(LicenceHooks.blockTick(block));
        assertFalse(LicenceApi.check(LicenceApi.Process.single(level, LicenceApi.BLOCK_TICK,
                net.minecraft.resources.ResourceLocation.parse("minecraft:furnace"), BlockPos.ZERO, List.of(), List.of())).allowed());
    }
}
