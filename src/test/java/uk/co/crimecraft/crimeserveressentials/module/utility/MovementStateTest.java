package uk.co.crimecraft.crimeserveressentials.module.utility;

import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MovementStateTest {
    private ServerPlayer player;
    private Abilities abilities;
    private MovementState state;
    private PermissionService permissions;
    private AttributeInstance walkAttribute;

    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach void setup() {
        player = mock(ServerPlayer.class);
        abilities = new Abilities();
        when(player.getAbilities()).thenReturn(abilities);
        when(player.getPersistentData()).thenReturn(new CompoundTag());
        walkAttribute = new AttributeInstance(Attributes.MOVEMENT_SPEED, ignored -> {});
        when(player.getAttribute(Attributes.MOVEMENT_SPEED)).thenReturn(walkAttribute);
        permissions = mock(PermissionService.class);
        state = new MovementState(permissions, () -> true);
    }

    @Test void disablingOwnedSurvivalFlightStopsFlying() {
        state.flight(player, true);
        abilities.flying = true;
        state.flight(player, false);
        assertFalse(abilities.mayfly);
        assertFalse(abilities.flying);
        assertFalse(state.hasFlight(player));
        verify(player, times(2)).onUpdateAbilities();
    }

    @Test void repeatedEnableDoesNotOverwriteOriginalBaseline() {
        state.flight(player, true);
        state.flight(player, true);
        state.flight(player, false);
        assertFalse(abilities.mayfly);
    }

    @Test void cleanupPreservesFlightFromAnotherMod() {
        abilities.mayfly = true;
        state.flight(player, true);
        state.flight(player, false);
        assertTrue(abilities.mayfly);
    }

    @Test void disablingInCreativePreservesNativeFlight() {
        state.flight(player, true);
        when(player.isCreative()).thenReturn(true);
        state.flight(player, false);
        assertTrue(abilities.mayfly);
    }

    @Test void enablingInCreativeDoesNotLeakFlightAfterSwitchingToSurvival() {
        abilities.mayfly = true;
        when(player.isCreative()).thenReturn(true);
        state.flight(player, true);
        when(player.isCreative()).thenReturn(false);
        state.flight(player, false);
        assertFalse(abilities.mayfly);
    }

    @Test void disablingUnownedFlightLeavesAbilitiesAlone() {
        abilities.mayfly = true;
        abilities.flying = true;
        state.flight(player, false);
        assertTrue(abilities.mayfly);
        assertTrue(abilities.flying);
    }

    @Test void speedUsesVanillaScaleAndKeepsOriginalBaseline() {
        abilities.setWalkingSpeed(0.15F);
        walkAttribute.setBaseValue(0.17);
        state.speed(player, false, 5);
        state.speed(player, false, 2);
        state.speed(player, true, 3);
        assertEquals(0.2F, abilities.getWalkingSpeed(), 0.0001F);
        assertEquals(0.2, walkAttribute.getBaseValue(), 0.0001);
        assertEquals(0.15F, abilities.getFlyingSpeed(), 0.0001F);
        assertEquals(0.15F, player.getPersistentData().getFloat("CrimeServerEssentialsWalkSpeed"), 0.0001F);
    }

    @Test void flightCommandsSynchronizeOwnershipIncludingZeroAndClearOnRevocation() {
        player.connection = mock(net.minecraft.server.network.ServerGamePacketListenerImpl.class);
        when(player.connection.hasChannel(FlightSpeedPayload.TYPE)).thenReturn(true);
        state.speed(player, true, 10);
        state.speed(player, true, 0);
        verify(player.connection, times(2)).send(new net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket(new FlightSpeedPayload(true)));
        state.tick(new PlayerTickEvent.Post(player));
        assertEquals(0.05F, abilities.getFlyingSpeed(), 0.0001F);
        verify(player.connection).send(new net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket(new FlightSpeedPayload(false)));
    }

    @Test void walkSpeedAndClientsWithoutChannelReceiveNoFlightOwnershipPacket() {
        player.connection = mock(net.minecraft.server.network.ServerGamePacketListenerImpl.class);
        when(player.connection.hasChannel(FlightSpeedPayload.TYPE)).thenReturn(true);
        state.speed(player, false, 10);
        verify(player.connection, never()).send(any(net.minecraft.network.protocol.Packet.class));
        when(player.connection.hasChannel(FlightSpeedPayload.TYPE)).thenReturn(false);
        state.speed(player, true, 10);
        state.logout(new PlayerEvent.PlayerLoggedOutEvent(player));
        verify(player.connection, never()).send(any(net.minecraft.network.protocol.Packet.class));
    }

    @Test void disabledModuleAndRespawnReleaseClientFlightOwnership() {
        player.connection = mock(net.minecraft.server.network.ServerGamePacketListenerImpl.class);
        when(player.connection.hasChannel(FlightSpeedPayload.TYPE)).thenReturn(true);
        state.speed(player, true, 10);
        new MovementState(permissions, () -> false).tick(new PlayerTickEvent.Post(player));
        state.speed(player, true, 3);
        var replacement = mock(ServerPlayer.class);
        when(replacement.getPersistentData()).thenReturn(new CompoundTag());
        when(replacement.getAbilities()).thenReturn(new Abilities());
        state.clonePlayer(new PlayerEvent.Clone(replacement, player, true));
        verify(player.connection, times(2)).send(new net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket(new FlightSpeedPayload(false)));
    }

    @Test void revocationRestoresOriginalSpeedsAndRemovesOwnedFlight() {
        abilities.setWalkingSpeed(0.15F);
        walkAttribute.setBaseValue(0.17);
        state.flight(player, true);
        abilities.flying = true;
        state.speed(player, false, 8);
        state.speed(player, true, 6);
        state.tick(new PlayerTickEvent.Post(player));
        assertFalse(abilities.mayfly);
        assertFalse(abilities.flying);
        assertEquals(0.15F, abilities.getWalkingSpeed(), 0.0001F);
        assertEquals(0.17, walkAttribute.getBaseValue(), 0.0001);
        assertEquals(0.05F, abilities.getFlyingSpeed(), 0.0001F);
        assertTrue(player.getPersistentData().isEmpty());
    }

    @Test void validFlightIsRestoredAfterVanillaResetsAbilities() {
        when(permissions.has(player, Permissions.FLY)).thenReturn(true);
        state.flight(player, true);
        abilities.mayfly = false;
        state.tick(new PlayerTickEvent.Post(player));
        assertTrue(abilities.mayfly);
        assertTrue(state.hasFlight(player));
    }

    @Test void logoutAndLoginAfterCrashBothClearSessionAbilities() {
        state.flight(player, true);
        state.speed(player, false, 5);
        state.logout(new PlayerEvent.PlayerLoggedOutEvent(player));
        assertFalse(abilities.mayfly);
        assertEquals(0.1F, abilities.getWalkingSpeed(), 0.0001F);
        state.flight(player, true);
        state.speed(player, true, 5);
        state.login(new PlayerEvent.PlayerLoggedInEvent(player));
        assertFalse(abilities.mayfly);
        assertEquals(0.05F, abilities.getFlyingSpeed(), 0.0001F);
        assertTrue(player.getPersistentData().isEmpty());
    }

    @Test void disablingModuleCleansUpEvenWhenPlayerStillHasPermission() {
        when(permissions.has(player, Permissions.FLY)).thenReturn(true);
        state.flight(player, true);
        var disabled = new MovementState(permissions, () -> false);
        disabled.tick(new PlayerTickEvent.Post(player));
        assertFalse(abilities.mayfly);
        assertFalse(state.hasFlight(player));
    }

    @Test void respawnDoesNotCarryModifiedWalkAttributeIntoReplacement() {
        walkAttribute.setBaseValue(0.17);
        state.speed(player, false, 8);
        var replacement = mock(ServerPlayer.class);
        var replacementAttribute = new AttributeInstance(Attributes.MOVEMENT_SPEED, ignored -> {});
        replacementAttribute.setBaseValue(walkAttribute.getBaseValue());
        when(replacement.getAbilities()).thenReturn(new Abilities());
        when(replacement.getPersistentData()).thenReturn(new CompoundTag());
        when(replacement.getAttribute(Attributes.MOVEMENT_SPEED)).thenReturn(replacementAttribute);
        state.clonePlayer(new PlayerEvent.Clone(replacement, player, true));
        assertEquals(0.17, replacementAttribute.getBaseValue(), 0.0001);
        assertEquals(0.17, walkAttribute.getBaseValue(), 0.0001);
        assertTrue(player.getPersistentData().isEmpty());
    }

    @Test void authorizedSprintFlightFitsBoundedMovementAllowance() {
        when(permissions.has(player, Permissions.FLY)).thenReturn(true);
        when(permissions.has(player, Permissions.SPEED_FLY)).thenReturn(true);
        state.flight(player, true);
        abilities.flying = true;
        for (int speed = 1; speed <= 10; speed++) {
            state.speed(player, true, speed);
            double terminalSpeed = 2 * abilities.getFlyingSpeed() / (1 - 0.91);
            float limit = state.movementThreshold(player, 100);
            assertTrue(terminalSpeed * terminalSpeed < limit);
            assertTrue(limit <= 225, "No unlimited movement exemption");
        }
        assertEquals(225, state.movementThreshold(player, 100), 0.001);
    }

    @Test void extraMovementAllowanceRequiresCurrentPermissionAndOwnedSpeed() {
        abilities.mayfly = true;
        abilities.flying = true;
        abilities.setFlyingSpeed(0.5F);
        when(permissions.has(player, Permissions.SPEED_FLY)).thenReturn(true);
        assertEquals(100, state.movementThreshold(player, 100));
        state.speed(player, true, 10);
        assertEquals(225, state.movementThreshold(player, 100), 0.001);
        when(permissions.has(player, Permissions.SPEED_FLY)).thenReturn(false);
        assertEquals(100, state.movementThreshold(player, 100));
        when(permissions.has(player, Permissions.SPEED_FLY)).thenReturn(true);
        state.flight(player, true);
        assertEquals(100, state.movementThreshold(player, 100));
        when(permissions.has(player, Permissions.FLY)).thenReturn(true);
        assertEquals(225, state.movementThreshold(player, 100), 0.001);
    }

    @Test void groundElytraDisabledAndInvalidSpeedsKeepVanillaChecks() {
        when(permissions.has(player, Permissions.SPEED_FLY)).thenReturn(true);
        state.speed(player, true, 10);
        abilities.mayfly = true;
        assertEquals(100, state.movementThreshold(player, 100));
        abilities.flying = true;
        when(player.isFallFlying()).thenReturn(true);
        assertEquals(100, state.movementThreshold(player, 100));
        when(player.isFallFlying()).thenReturn(false);
        assertEquals(100, new MovementState(permissions, () -> false).movementThreshold(player, 100));
        for (float speed : new float[]{Float.NaN, Float.POSITIVE_INFINITY, -1, 1}) {
            abilities.setFlyingSpeed(speed);
            assertEquals(100, state.movementThreshold(player, 100));
        }
    }

    @Test void movementMixinIsAppliedToActualServerHandler() {
        assertTrue(java.util.Arrays.stream(net.minecraft.server.network.ServerGamePacketListenerImpl.class.getDeclaredMethods())
                .anyMatch(method -> method.getName().contains("crimeserveressentials$flightMovementThreshold")));
    }
}
