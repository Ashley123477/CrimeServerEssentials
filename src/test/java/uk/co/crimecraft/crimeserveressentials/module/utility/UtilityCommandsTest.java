package uk.co.crimecraft.crimeserveressentials.module.utility;

import java.util.HashSet;
import java.util.Set;
import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.co.crimecraft.crimeserveressentials.permission.PermissionService;
import uk.co.crimecraft.crimeserveressentials.permission.Permissions;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UtilityCommandsTest {
    private CommandDispatcher<CommandSourceStack> dispatcher;
    private CommandSourceStack source;
    private ServerPlayer player;
    private PermissionService permissions;
    private MovementState movement;
    private final Set<String> grants = new HashSet<>();

    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach void setup() throws CommandSyntaxException {
        source = mock(CommandSourceStack.class);
        player = mock(ServerPlayer.class);
        when(source.getPlayerOrException()).thenReturn(player);
        when(source.getEntity()).thenReturn(player);
        when(player.isAlive()).thenReturn(true);
        when(player.getAbilities()).thenReturn(new net.minecraft.world.entity.player.Abilities());
        when(player.getMaxHealth()).thenReturn(20F);
        when(player.getGameProfile()).thenReturn(new GameProfile(java.util.UUID.randomUUID(), "Tester"));
        permissions = mock(PermissionService.class);
        when(permissions.has(eq(source), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        when(permissions.has(eq(player), anyString())).thenAnswer(call -> grants.contains(call.getArgument(1)));
        movement = mock(MovementState.class);
        dispatcher = new CommandDispatcher<>();
        new UtilityCommands(permissions, movement, () -> true).register(dispatcher);
    }

    @Test void commandsAreHiddenWithoutPermissionEvenForAnOperatorSource() {
        when(source.hasPermission(4)).thenReturn(true);
        for (var command : dispatcher.getRoot().getChildren()) assertFalse(command.canUse(source));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("heal", source));
        verify(player, never()).setHealth(anyFloat());
    }

    @Test void healExecutesWhenGranted() throws CommandSyntaxException {
        grants.add(Permissions.HEAL);
        assertEquals(1, dispatcher.execute("heal", source));
        verify(player).setHealth(20F);
    }

    @Test void parsedCommandIsRejectedAfterRevocation() {
        grants.add(Permissions.HEAL);
        var parsed = dispatcher.parse("heal", source);
        grants.clear();
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        verify(player, never()).setHealth(anyFloat());
    }

    @Test void othersBranchRequiresExtraNode() {
        grants.add(Permissions.FLY);
        var target = dispatcher.getRoot().getChild("fly").getChild("player");
        assertFalse(target.canUse(source));
        grants.add(Permissions.others(Permissions.FLY));
        assertTrue(target.canUse(source));
    }

    @Test void flyStateIsExplicitAndToggleUsesOwnedState() throws CommandSyntaxException {
        grants.add(Permissions.FLY);
        dispatcher.execute("fly on", source);
        verify(movement).flight(player, true);
        when(movement.hasFlight(player)).thenReturn(true);
        dispatcher.execute("fly", source);
        verify(movement).flight(player, false);
    }

    @Test void speedTypesHaveIndependentPermissionsAndRejectOutOfRangeValues() throws CommandSyntaxException {
        grants.add(Permissions.SPEED_FLY);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("speed walk 3", source));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("speed fly 11", source));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("speed fly -1", source));
        dispatcher.execute("speed fly 3", source);
        verify(movement).speed(player, true, 3);
    }

    @Test void deadPlayersCannotBeHealedOrGrantedFlight() {
        grants.add(Permissions.HEAL);
        grants.add(Permissions.FLY);
        when(player.isAlive()).thenReturn(false);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("heal", source));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("fly on", source));
        verifyNoInteractions(movement);
    }

    @Test void automaticSpeedUsesCurrentFlightStateRatherThanFlightAllowance() throws CommandSyntaxException {
        grants.addAll(Set.of(Permissions.SPEED_WALK, Permissions.SPEED_FLY));
        player.getAbilities().mayfly = true;
        dispatcher.execute("speed 10", source);
        verify(movement).speed(player, false, 10);
        player.getAbilities().flying = true;
        dispatcher.execute("speed 4", source);
        verify(movement).speed(player, true, 4);
    }

    @Test void automaticSpeedChecksSelectedPermissionWithoutFallingBack() {
        grants.add(Permissions.SPEED_WALK);
        player.getAbilities().flying = true;
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("speed 10", source));
        grants.clear(); grants.add(Permissions.SPEED_FLY);
        player.getAbilities().flying = false;
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("speed 10", source));
        verifyNoInteractions(movement);
    }

    @Test void automaticSpeedDeterminesStateAndRechecksPermissionAtExecution() throws CommandSyntaxException {
        grants.addAll(Set.of(Permissions.SPEED_WALK, Permissions.SPEED_FLY));
        var parsed = dispatcher.parse("speed 5", source);
        player.getAbilities().flying = true;
        dispatcher.execute(parsed);
        verify(movement).speed(player, true, 5);
        var revoked = dispatcher.parse("speed 6", source);
        grants.remove(Permissions.SPEED_FLY);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(revoked));
        verify(movement, never()).speed(player, true, 6);
    }

    @Test void explicitSpeedStillOverridesCurrentStateAndAutomaticBoundsAreEnforced() throws CommandSyntaxException {
        grants.addAll(Set.of(Permissions.SPEED_WALK, Permissions.SPEED_FLY));
        player.getAbilities().flying = true;
        dispatcher.execute("speed walk 2", source);
        verify(movement).speed(player, false, 2);
        player.getAbilities().flying = false;
        dispatcher.execute("speed fly 3", source);
        verify(movement).speed(player, true, 3);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("speed 11", source));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("speed -1", source));
    }

    @Test void disabledModuleRejectsPreviouslyRegisteredCommands() {
        grants.add(Permissions.HEAL);
        var enabled = new java.util.concurrent.atomic.AtomicBoolean(true);
        dispatcher = new CommandDispatcher<>();
        new UtilityCommands(permissions, movement, enabled::get).register(dispatcher);
        var parsed = dispatcher.parse("heal", source);
        enabled.set(false);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute(parsed));
        assertFalse(dispatcher.getRoot().getChild("heal").canUse(source));
    }
    private AdminData feedData(){
        var server=mock(net.minecraft.server.MinecraftServer.class);var world=mock(net.minecraft.server.level.ServerLevel.class);var storage=mock(net.minecraft.world.level.storage.DimensionDataStorage.class);var data=new AdminData();
        when(player.getServer()).thenReturn(server);when(source.getServer()).thenReturn(server);when(server.overworld()).thenReturn(world);when(world.getDataStorage()).thenReturn(storage);
        when(storage.computeIfAbsent(any(),eq("crimeserveressentials_admin"))).thenReturn(data);var id=player.getGameProfile().getId();when(player.getUUID()).thenReturn(id);
        when(player.getFoodData()).thenReturn(new net.minecraft.world.food.FoodData());return data;
    }
    @Test void feedCooldownUsesLiveMetadataAndSurvivesCommandServiceRecreation()throws Exception{
        var data=feedData();var now=new java.util.concurrent.atomic.AtomicLong(1000000);grants.add(Permissions.FEED);when(permissions.meta(player,"feed-cooldown-seconds")).thenReturn(java.util.Optional.of("600"));
        dispatcher=new CommandDispatcher<>();new UtilityCommands(permissions,movement,()->true,now::get,()->300).register(dispatcher);dispatcher.execute("feed",source);
        assertEquals(20,player.getFoodData().getFoodLevel());assertEquals(now.get(),data.player(player.getUUID()).getLong("feedLastUsedAt"));
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("feed",source));
        dispatcher=new CommandDispatcher<>();new UtilityCommands(permissions,movement,()->true,now::get,()->300).register(dispatcher);now.addAndGet(61000);
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("feed",source));when(permissions.meta(player,"feed-cooldown-seconds")).thenReturn(java.util.Optional.of("60"));dispatcher.execute("feed",source);
        var persisted=AdminData.load(data.save(new net.minecraft.nbt.CompoundTag(),null),null);assertEquals(now.get(),persisted.player(player.getUUID()).getLong("feedLastUsedAt"));
    }
    @Test void feedStaffBypassStillRequiresBasePermissionAndInvalidMetadataFailsClosed()throws Exception{
        feedData();var now=new java.util.concurrent.atomic.AtomicLong(1000000);grants.add(Permissions.FEED);
        dispatcher=new CommandDispatcher<>();new UtilityCommands(permissions,movement,()->true,now::get,()->300).register(dispatcher);
        when(permissions.meta(player,"feed-cooldown-seconds")).thenReturn(java.util.Optional.of("invalid"));assertThrows(CommandSyntaxException.class,()->dispatcher.execute("feed",source));
        grants.add(Permissions.PREFIX+"feed.cooldown.bypass");dispatcher.execute("feed",source);dispatcher.execute("feed",source);
        var parsed=dispatcher.parse("feed",source);grants.remove(Permissions.FEED);assertThrows(CommandSyntaxException.class,()->dispatcher.execute(parsed));
    }
    @Test void feedZeroMetadataAllowsRepeatedUsesAndFallbackIsApplied()throws Exception{
        feedData();var now=new java.util.concurrent.atomic.AtomicLong(1000000);grants.add(Permissions.FEED);
        dispatcher=new CommandDispatcher<>();new UtilityCommands(permissions,movement,()->true,now::get,()->300).register(dispatcher);dispatcher.execute("feed",source);assertThrows(CommandSyntaxException.class,()->dispatcher.execute("feed",source));
        when(permissions.meta(player,"feed-cooldown-seconds")).thenReturn(java.util.Optional.of("0"));dispatcher.execute("feed",source);dispatcher.execute("feed",source);
    }
}
