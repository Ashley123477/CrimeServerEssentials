package uk.co.crimecraft.crimeserveressentials.module.audit;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.SharedConstants;
import net.minecraft.server.*;
import net.minecraft.server.level.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.item.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuditServiceTest {
    @TempDir Path directory;
    private AuditService audit;
    private MinecraftServer server;
    private ServerLevel level;
    private AtomicReference<BlockState> state;
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void setup() throws Exception {
        server=mock(MinecraftServer.class); level=mock(ServerLevel.class); state=new AtomicReference<>(Blocks.STONE.defaultBlockState());
        when(server.getWorldPath(any())).thenReturn(directory); when(server.isSameThread()).thenReturn(true);
        when(level.getServer()).thenReturn(server); when(level.hasChunkAt(any())).thenReturn(true);
        when(level.getBlockState(any())).thenAnswer(c->state.get()); when(level.dimension()).thenReturn(Level.OVERWORLD);
        when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        audit=new AuditService(server); rows();
    }
    @AfterEach void stop() { audit.stop(); }
    private List<AuditRecord> rows() throws Exception { return audit.store().query(new AuditQuery(0,null,null,null,null,null,null,null,null,null,100,0)).get(); }
    @Test void revertedPlacementLeavesNoFalseSuccessfulRecord() throws Exception {
        AuditService.changing(level,BlockPos.ZERO,Blocks.DIRT.defaultBlockState());
        state.set(Blocks.DIRT.defaultBlockState()); state.set(Blocks.STONE.defaultBlockState());
        audit.flush(); assertTrue(rows().isEmpty());
    }
    @Test void stagedEventsConsumeTheSameBudgetUntilDatabaseCompletion() throws Exception {
        audit.record(level, BlockPos.ZERO, "a", "Alice", "block", "stone", "detail", "before", "after", "t");
        assertTrue(audit.store().statistics().bufferedBytes() > 0);
        audit.flush(); assertEquals(1, rows().size());
        assertEquals(0, audit.store().statistics().bufferedBytes());
    }
    @Test void rejectedTransferLegRemovesTheEntireStagedTransactionAndKeepsUnrelatedEvents() throws Exception {
        int old=uk.co.crimecraft.crimeserveressentials.EssentialsConfig.AUDIT_BUFFER_MIB.get();
        audit.stop();uk.co.crimecraft.crimeserveressentials.EssentialsConfig.AUDIT_BUFFER_MIB.set(1);
        try {
            audit=new AuditService(server);rows();String details="x".repeat(400000);
            audit.record(level,BlockPos.ZERO,"a","Player","bank","source",details,"100","75","transfer");
            audit.record(level,BlockPos.ZERO,"a","Player","bank","recipient",details,"0","25","transfer");
            audit.record(level,BlockPos.ZERO,"b","Other","block","stone","valid","before","after","other");
            audit.flush();var saved=rows();assertEquals(1,saved.size());assertEquals("other",saved.getFirst().transaction());
            var rejected=audit.store().listQuarantine(1,false).get().getFirst();assertEquals("transfer",rejected.transaction());assertEquals(2,rejected.records());assertEquals(0,audit.store().statistics().bufferedBytes());
        } finally { uk.co.crimecraft.crimeserveressentials.EssentialsConfig.AUDIT_BUFFER_MIB.set(old); }
    }
    @Test void recordCountPressureAlsoRemovesEarlierLegsOfRejectedTransactions() throws Exception {
        var config=uk.co.crimecraft.crimeserveressentials.EssentialsConfig.AUDIT_QUEUE;int old=config.get();config.set(100);
        try {
            audit.record(level,BlockPos.ZERO,"a","P","bank","source","","100","75","shared");
            for(int i=0;i<99;i++)audit.record(level,BlockPos.ZERO,"b","P","block","stone","","before","after","other-"+i);
            audit.record(level,BlockPos.ZERO,"a","P","bank","target","","0","25","shared");
            audit.flush();var saved=rows();assertEquals(99,saved.size());assertTrue(saved.stream().noneMatch(r->r.transaction().equals("shared")));
            assertEquals(2,audit.store().listQuarantine(1,false).get().getFirst().records());
        } finally { config.set(old); }
    }
    @Test void actorAndFullSnapshotsSurviveDeferredFinalization() throws Exception {
        var player=mock(ServerPlayer.class); var id=UUID.randomUUID();
        when(player.getUUID()).thenReturn(id); when(player.getGameProfile()).thenReturn(new com.mojang.authlib.GameProfile(id,"Alice"));
        String tx;
        try(var scope=AuditContext.open(player,"break",BlockPos.ZERO)) {
            tx=AuditContext.current().transaction(); AuditService.changing(level,BlockPos.ZERO,Blocks.AIR.defaultBlockState()); state.set(Blocks.AIR.defaultBlockState());
        }
        assertNull(AuditContext.current()); audit.flush(); var row=rows().getFirst();
        assertEquals(id.toString(),row.actor()); assertEquals("Alice",row.name()); assertEquals(tx,row.transaction());
        assertTrue(row.before().contains("minecraft:stone")); assertTrue(row.after().contains("minecraft:air"));
    }
    @Test void dirtyContainerCapturesAutomationItemComponentsAndIgnoresUnchangedDirtyCalls() throws Exception {
        state.set(Blocks.CHEST.defaultBlockState()); var chest=new ChestBlockEntity(BlockPos.ZERO,state.get()); chest.setLevel(level);
        when(level.getBlockEntity(BlockPos.ZERO)).thenReturn(chest); AuditService.baseline(chest);
        chest.setItem(0,new ItemStack(Items.DIAMOND,3)); audit.flush();
        var row=rows().getFirst(); assertEquals("block_entity",row.action()); assertEquals("#environment",row.name());
        assertTrue(row.after().contains("minecraft:diamond")); assertTrue(row.after().contains("3"));
        chest.setChanged(); audit.flush(); assertEquals(1,rows().size());
    }
    @Test void optionalActualBankSetterRecordsClampedValuesAndOmitsNoop() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(net.neoforged.fml.ModList.get().isLoaded("ceconomy"));
        var type=Class.forName("com.ashley.ceconomy.api.currency.inventory.BlockCurrencyInventory");
        var bank=type.getConstructor(long.class).newInstance(Long.MAX_VALUE); var setter=type.getMethod("setCurrency",long.class);
        setter.invoke(bank,Long.MAX_VALUE); setter.invoke(bank,Long.MAX_VALUE); audit.flush();
        var result=rows(); assertEquals(1,result.size()); assertEquals("0",result.getFirst().before()); assertEquals(Long.toString(Long.MAX_VALUE),result.getFirst().after());
        assertEquals("bank",result.getFirst().action()); assertEquals("#unlocated",result.getFirst().dimension());
    }
    @Test void nestedExceptionRestoresPriorActorAndTransaction() {
        var p=mock(ServerPlayer.class); var id=UUID.randomUUID(); when(p.getUUID()).thenReturn(id);
        when(p.getGameProfile()).thenReturn(new com.mojang.authlib.GameProfile(id,"Alice"));
        try(var outer=AuditContext.open(p,"outer",BlockPos.ZERO)) {
            String tx=AuditContext.current().transaction();
            assertThrows(IllegalStateException.class,()->{try(var inner=AuditContext.open(p,"inner",BlockPos.ZERO)) { assertEquals(tx,AuditContext.current().transaction()); throw new IllegalStateException(); }});
            assertEquals("outer",AuditContext.current().cause());
        }
        assertNull(AuditContext.current());
    }
    @Test void optionalActualTransferLinksBothBalanceLegsAndRejectsUnaffordableTransferWithoutRecords() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(net.neoforged.fml.ModList.get().isLoaded("ceconomy"));
        var bankType=Class.forName("com.ashley.ceconomy.api.currency.inventory.BlockCurrencyInventory");
        var base=Class.forName("com.ashley.ceconomy.api.currency.inventory.CurrencyInventory");
        var source=bankType.getConstructor(long.class).newInstance(100L); var target=bankType.getConstructor(long.class).newInstance(100L);
        bankType.getMethod("setCurrency",long.class).invoke(source,75L); audit.flush();
        var transfer=Class.forName("com.ashley.ceconomy.api.currency.CurrencyHelper").getMethod("tryTransferCurrency",base,base,long.class);
        assertEquals(true,transfer.invoke(null,source,target,25L)); audit.flush();
        var result=rows(); assertEquals(3,result.size()); assertEquals(result.get(0).transaction(),result.get(1).transaction());
        assertEquals("25",result.get(0).after()); assertEquals("50",result.get(1).after());
        assertEquals(false,transfer.invoke(null,source,target,200L)); audit.flush(); assertEquals(3,rows().size());
    }
}
