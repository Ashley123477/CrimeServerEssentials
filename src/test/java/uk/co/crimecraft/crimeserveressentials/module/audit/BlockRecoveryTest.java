package uk.co.crimecraft.crimeserveressentials.module.audit;

import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BlockRecoveryTest {
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    private ServerLevel level(AtomicReference<BlockState> state) {
        var level=mock(ServerLevel.class);
        when(level.hasChunkAt(any())).thenReturn(true); when(level.getBlockState(any())).thenAnswer(c->state.get());
        when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        when(level.holderLookup(net.minecraft.core.registries.Registries.BLOCK)).thenReturn(BuiltInRegistries.BLOCK.asLookup());
        when(level.setBlock(any(),any(),anyInt())).thenAnswer(c->{ state.set(c.getArgument(1)); return true; });
        return level;
    }
    @Test void changesAndRestoresOneBlockWithoutDropsOrChunkLoads() throws Exception {
        var state=new AtomicReference<>(Blocks.STONE.defaultBlockState()); var level=level(state); var pos=new BlockPos(-1,64,-1);
        var stone=BlockSnapshot.capture(level,pos); state.set(Blocks.DIRT.defaultBlockState()); var dirt=BlockSnapshot.capture(level,pos); state.set(Blocks.STONE.defaultBlockState());
        BlockRecovery.apply(level,pos,stone,dirt); assertEquals(Blocks.DIRT.defaultBlockState(),state.get());
        BlockRecovery.apply(level,pos,dirt,stone); assertEquals(Blocks.STONE.defaultBlockState(),state.get());
        verify(level,never()).destroyBlock(any(),anyBoolean());
    }
    @Test void newerStateOrMissingRegistryEntryPreventsAnyWrite() throws Exception {
        var state=new AtomicReference<>(Blocks.STONE.defaultBlockState()); var level=level(state); var pos=BlockPos.ZERO;
        var stone=BlockSnapshot.capture(level,pos); state.set(Blocks.DIRT.defaultBlockState());
        assertThrows(IllegalStateException.class,()->BlockRecovery.apply(level,pos,stone,stone));
        state.set(Blocks.STONE.defaultBlockState());
        assertThrows(IllegalArgumentException.class,()->BlockRecovery.apply(level,pos,stone,new BlockSnapshot("{Name:\"removed:machine\"}","")));
        verify(level,never()).setBlock(any(),any(),anyInt());
    }
    @Test void partialFailureCompensatesToTheOriginalState() throws Exception {
        var state=new AtomicReference<>(Blocks.STONE.defaultBlockState()); var level=level(state); var pos=BlockPos.ZERO;
        var stone=BlockSnapshot.capture(level,pos); state.set(Blocks.DIRT.defaultBlockState()); var dirt=BlockSnapshot.capture(level,pos); state.set(Blocks.STONE.defaultBlockState());
        doThrow(new IllegalStateException("update failed")).doNothing().when(level).sendBlockUpdated(any(),any(),any(),anyInt());
        assertThrows(IllegalStateException.class,()->BlockRecovery.apply(level,pos,stone,dirt));
        assertEquals(Blocks.STONE.defaultBlockState(),state.get());
    }
}
