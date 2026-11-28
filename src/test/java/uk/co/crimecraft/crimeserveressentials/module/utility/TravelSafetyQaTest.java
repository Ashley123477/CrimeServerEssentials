package uk.co.crimecraft.crimeserveressentials.module.utility;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Independent QA probes: real vanilla block states, mocked world and player. */
class TravelSafetyQaTest {
    private ServerPlayer player;
    private ServerLevel level;
    private final Vec3 destination = new Vec3(0.5, 64, 0.5);
    private final BlockPos feet = new BlockPos(0,64,0);
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void setup() {
        player=mock(ServerPlayer.class);level=mock(ServerLevel.class);
        when(level.getWorldBorder()).thenReturn(new WorldBorder());
        when(level.getMinBuildHeight()).thenReturn(-64);when(level.getMaxBuildHeight()).thenReturn(320);
        when(player.position()).thenReturn(Vec3.ZERO);
        when(player.getBoundingBox()).thenReturn(new AABB(-0.3,0,-0.3,0.3,1.8,0.3));
        when(level.noCollision(eq(player),any(AABB.class))).thenReturn(true);
        when(level.getBlockState(any(BlockPos.class))).thenReturn(Blocks.AIR.defaultBlockState());
        when(level.getBlockState(feet.below())).thenReturn(Blocks.STONE.defaultBlockState());
    }
    private void teleport() throws Exception { TravelCommands.teleport(player,level,destination,0,0); }
    @Test void safeStoneDestinationTeleportsAndClearsFall() throws Exception {
        player.fallDistance=20;teleport();assertEquals(0,player.fallDistance);
        verify(player).stopRiding();verify(player).setDeltaMovement(Vec3.ZERO);
        verify(player).teleportTo(level,0.5,64,0.5,java.util.Set.of(),0,0);
    }
    @Test void ordinaryFireIsRejected() {when(level.getBlockState(feet)).thenReturn(Blocks.FIRE.defaultBlockState());assertThrows(CommandSyntaxException.class,()->teleport());}
    @Test void soulFireMustBeRejected() {when(level.getBlockState(feet)).thenReturn(Blocks.SOUL_FIRE.defaultBlockState());assertThrows(CommandSyntaxException.class,()->teleport());}
    @Test void lavaIsRejected() {when(level.getBlockState(feet)).thenReturn(Blocks.LAVA.defaultBlockState());assertThrows(CommandSyntaxException.class,()->teleport());}
    @Test void waterIsRejected() {when(level.getBlockState(feet)).thenReturn(Blocks.WATER.defaultBlockState());assertThrows(CommandSyntaxException.class,()->teleport());}
    private void topWater() throws Exception {
        when(player.serverLevel()).thenReturn(level);
        when(level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, 0, 0)).thenReturn(65);
        when(level.getBlockState(feet)).thenReturn(Blocks.WATER.defaultBlockState());
        TravelCommands.top(player);
    }
    @Test void topLandsInsideSurfaceWaterWithoutSolidFloor() throws Exception {
        when(level.getBlockState(feet.below())).thenReturn(Blocks.WATER.defaultBlockState());
        player.fallDistance=20; topWater(); assertEquals(0,player.fallDistance);
        verify(player).teleportTo(level,0.5,64,0.5,java.util.Set.of(),0,0);
    }
    @Test void topWaterStillRejectsObstruction() {
        when(level.noCollision(eq(player),any(AABB.class))).thenReturn(false);
        assertThrows(CommandSyntaxException.class, this::topWater);
    }
    @Test void topWaterStillRejectsMagmaUnderShallowWater() {
        when(level.getBlockState(feet.below())).thenReturn(Blocks.MAGMA_BLOCK.defaultBlockState());
        assertThrows(CommandSyntaxException.class, this::topWater);
    }
    @Test void topWaterStillRejectsLavaAtHead() {
        when(level.getBlockState(feet.above())).thenReturn(Blocks.LAVA.defaultBlockState());
        assertThrows(CommandSyntaxException.class, this::topWater);
    }
    @Test void topLandsAboveLeafCanopy() throws Exception {
        when(player.serverLevel()).thenReturn(level);
        when(level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, 0, 0)).thenReturn(65);
        when(level.getBlockState(feet)).thenReturn(Blocks.OAK_LEAVES.defaultBlockState());
        TravelCommands.top(player);
        verify(player).teleportTo(level,0.5,65,0.5,java.util.Set.of(),0,0);
    }
    @Test void topStillWorksOnSolidGround() throws Exception {
        when(player.serverLevel()).thenReturn(level);
        when(level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, 0, 0)).thenReturn(64);
        TravelCommands.top(player);
        verify(player).teleportTo(level,0.5,64,0.5,java.util.Set.of(),0,0);
    }
    @Test void magmaFloorIsRejected() {when(level.getBlockState(feet.below())).thenReturn(Blocks.MAGMA_BLOCK.defaultBlockState());assertThrows(CommandSyntaxException.class,()->teleport());}
    @Test void missingFloorIsRejected() {when(level.getBlockState(feet.below())).thenReturn(Blocks.AIR.defaultBlockState());assertThrows(CommandSyntaxException.class,()->teleport());}
    @Test void obstructionIsRejected() {when(level.noCollision(eq(player),any(AABB.class))).thenReturn(false);assertThrows(CommandSyntaxException.class,()->teleport());}
    @Test void nonfiniteCoordinatesAreRejected() {assertThrows(CommandSyntaxException.class,()->TravelCommands.teleport(player,level,new Vec3(Double.NaN,64,0),0,0));}
    @Test void buildHeightBoundaryIsRejected() {assertThrows(CommandSyntaxException.class,()->TravelCommands.teleport(player,level,new Vec3(0,320,0),0,0));}
    @Test void worldBorderIsRejected() {assertThrows(CommandSyntaxException.class,()->TravelCommands.teleport(player,level,new Vec3(40000000,64,0),0,0));}
}
