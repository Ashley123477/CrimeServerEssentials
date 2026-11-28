package uk.co.crimecraft.crimeserveressentials.permission;

import java.util.Optional;
import java.util.UUID;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.cacheddata.CachedPermissionData;
import net.luckperms.api.model.user.User;
import net.luckperms.api.query.QueryOptions;
import net.luckperms.api.util.Tristate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PermissionServiceTest {
    private final UUID uuid = UUID.randomUUID();
    private LuckPerms api;
    private User user;
    private CachedPermissionData data;
    private QueryOptions options;
    private PermissionService service;

    @BeforeEach void setup() {
        api = mock(LuckPerms.class, RETURNS_DEEP_STUBS);
        user = mock(User.class, RETURNS_DEEP_STUBS);
        options = mock(QueryOptions.class);
        data = mock(CachedPermissionData.class);
        when(data.checkPermission(anyString())).thenReturn(Tristate.UNDEFINED);
        when(api.getUserManager().getUser(uuid)).thenReturn(user);
        when(api.getContextManager().getQueryOptions(user)).thenReturn(Optional.of(options));
        when(user.getCachedData().getPermissionData(options)).thenReturn(data);
        service = new PermissionService(() -> api);
    }

    @Test void allowsOnlyExplicitLuckPermsTrue() {
        for (var result : Tristate.values()) {
            when(data.checkPermission(Permissions.FLY)).thenReturn(result);
            assertEquals(result == Tristate.TRUE, service.has(uuid, Permissions.FLY));
        }
    }

    @Test void commandRootAloneSuppliesCommandPermissionsIncludingTargeting() {
        when(data.checkPermission(CommandGate.node("back"))).thenReturn(Tristate.TRUE);
        assertTrue(service.has(uuid, Permissions.PREFIX + "back"));
        when(data.checkPermission(CommandGate.node("back"))).thenReturn(Tristate.FALSE);
        assertFalse(service.has(uuid, Permissions.PREFIX + "back"));
        when(data.checkPermission(CommandGate.node("heal"))).thenReturn(Tristate.TRUE);
        assertTrue(service.has(uuid, Permissions.HEAL));
        assertTrue(service.has(uuid, Permissions.others(Permissions.HEAL)));
        assertFalse(service.has(uuid, Permissions.FEED));
        when(data.checkPermission(CommandGate.node("heal"))).thenReturn(Tristate.UNDEFINED);
        assertFalse(service.has(uuid, Permissions.HEAL));
    }

    @Test void explicitDenyOnFeatureNodeOverridesCommandGrant() {
        when(data.checkPermission(CommandGate.node("enderchest"))).thenReturn(Tristate.TRUE);
        String others = Permissions.others(Permissions.ENDERCHEST);
        assertTrue(service.has(uuid, Permissions.ENDERCHEST));
        assertTrue(service.has(uuid, others));
        assertTrue(service.has(uuid, Permissions.ENDERCHEST_EDIT));
        when(data.checkPermission(others)).thenReturn(Tristate.FALSE);
        when(data.checkPermission(Permissions.ENDERCHEST_EDIT)).thenReturn(Tristate.FALSE);
        when(data.checkPermission(Permissions.ENDERCHEST_OFFLINE)).thenReturn(Tristate.FALSE);
        assertTrue(service.has(uuid, Permissions.ENDERCHEST));
        assertFalse(service.has(uuid, others));
        assertFalse(service.has(uuid, Permissions.ENDERCHEST_EDIT));
        assertFalse(service.has(uuid, Permissions.ENDERCHEST_OFFLINE));

        when(data.checkPermission(CommandGate.node("heal"))).thenReturn(Tristate.TRUE);
        when(data.checkPermission(Permissions.others(Permissions.HEAL))).thenReturn(Tristate.FALSE);
        assertTrue(service.has(uuid, Permissions.HEAL));
        assertFalse(service.has(uuid, Permissions.others(Permissions.HEAL)));

        when(data.checkPermission(CommandGate.node("gmc"))).thenReturn(Tristate.TRUE);
        when(data.checkPermission(Permissions.PREFIX + "gamemode.creative.others")).thenReturn(Tristate.FALSE);
        assertTrue(service.has(uuid, Permissions.PREFIX + "gamemode.creative"));
        assertFalse(service.has(uuid, Permissions.PREFIX + "gamemode.creative.others"));
    }

    @Test void targetProtectionsAreCheckedForOfflinePlayersAndFailClosed() {
        var offline = UUID.randomUUID();
        var stored = mock(User.class, RETURNS_DEEP_STUBS);
        var staticOptions = mock(QueryOptions.class);
        var storedData = mock(CachedPermissionData.class);
        when(api.getUserManager().getUser(offline)).thenReturn(null);
        when(api.getContextManager().getStaticQueryOptions()).thenReturn(staticOptions);
        when(stored.getCachedData().getPermissionData(staticOptions)).thenReturn(storedData);
        when(storedData.checkPermission(anyString())).thenReturn(Tristate.UNDEFINED);
        when(storedData.checkPermission(Permissions.PREFIX + "ban.exempt")).thenReturn(Tristate.TRUE);
        when(api.getUserManager().loadUser(offline)).thenReturn(java.util.concurrent.CompletableFuture.completedFuture(stored));
        assertEquals(Optional.of(true), service.targetHas(offline, null, Permissions.PREFIX + "ban.exempt"));
        assertEquals(Optional.of(false), service.targetHas(offline, null, Permissions.PREFIX + "mute.exempt"));
        verify(api.getUserManager(), times(2)).cleanupUser(stored);

        when(api.getUserManager().loadUser(offline)).thenReturn(java.util.concurrent.CompletableFuture.failedFuture(new RuntimeException("db down")));
        assertEquals(Optional.empty(), service.targetHas(offline, null, Permissions.PREFIX + "ban.exempt"));
        assertEquals(Optional.empty(), new PermissionService(() -> { throw new IllegalStateException("Not loaded"); })
                .targetHas(offline, null, Permissions.PREFIX + "ban.exempt"));
    }

    @Test void modBundleAllowsEveryOwnedRootButNotOtherModsOrUnknownCommands() {
        var owned=java.util.Set.of("/set","/wand","undo","we","worldedit:set");
        service=new PermissionService(()->api,root->owned.contains(root)?"worldedit":null);
        when(data.checkPermission(CommandGate.modNode("worldedit"))).thenReturn(Tristate.TRUE);
        for(String root:owned)assertTrue(service.has(uuid,CommandGate.node(root)),root);
        assertFalse(service.has(uuid,CommandGate.node("give")));
        assertFalse(service.has(uuid,CommandGate.node("unknown")));
        when(data.checkPermission(CommandGate.node("/set"))).thenReturn(Tristate.FALSE);
        assertFalse(service.has(uuid,CommandGate.node("/set")));
        assertTrue(service.has(uuid,CommandGate.node("/wand")));
        when(data.checkPermission(CommandGate.modNode("worldedit"))).thenReturn(Tristate.UNDEFINED);
        assertFalse(service.has(uuid,CommandGate.node("/wand")));
        when(data.checkPermission(CommandGate.node("/wand"))).thenReturn(Tristate.TRUE);
        assertTrue(service.has(uuid,CommandGate.node("/wand")));
    }

    @Test void cseModBundleSuppliesLegacyCommandChecksWithoutGrantingProtectedFeatures() {
        service=new PermissionService(()->api,root->"crimeserveressentials");
        when(data.checkPermission(CommandGate.modNode("crimeserveressentials"))).thenReturn(Tristate.TRUE);
        assertTrue(service.has(uuid,Permissions.AFK));
        assertTrue(service.has(uuid,Permissions.HEAL));
        assertTrue(service.has(uuid,Permissions.others(Permissions.HEAL)));
        for(String node:java.util.List.of(Permissions.AFK_EXEMPT,Permissions.CHAT_COLOR,Permissions.NICK_COLOR,Permissions.tag("vip")))
            assertFalse(service.has(uuid,node),node);
        when(api.getContextManager().getQueryOptions(user)).thenReturn(Optional.empty());
        assertFalse(service.has(uuid,Permissions.AFK));
        assertFalse(service.has(uuid,CommandGate.node("afk")));
    }

    @Test void aliasesSupplyTheirCommandPermissionsWithoutUnlockingFeatures() {
        when(data.checkPermission(CommandGate.node("r"))).thenReturn(Tristate.TRUE);
        assertTrue(service.has(uuid, Permissions.PREFIX + "reply"));
        assertTrue(service.has(uuid, Permissions.PREFIX + "msg"));
        when(data.checkPermission(CommandGate.node("tags"))).thenReturn(Tristate.TRUE);
        assertTrue(service.has(uuid, Permissions.TAGS));
        assertTrue(service.has(uuid, Permissions.TAGS_SEARCH));
        assertFalse(service.has(uuid, Permissions.tag("vip")));
        for (String suffix : java.util.List.of("freeze.exempt", "feed.cooldown.bypass", "chat.color", "nick.color", "vanish.see")) {
            when(data.checkPermission(CommandGate.node(suffix.split("\\.")[0]))).thenReturn(Tristate.TRUE);
            assertFalse(service.has(uuid, Permissions.PREFIX + suffix), suffix);
        }
    }

    @Test void missingUserAndMissingOnlineContextDenyAccess() {
        when(api.getUserManager().getUser(uuid)).thenReturn(null);
        assertFalse(service.has(uuid, Permissions.FLY));
        when(api.getUserManager().getUser(uuid)).thenReturn(user);
        when(api.getContextManager().getQueryOptions(user)).thenReturn(Optional.empty());
        assertFalse(service.has(uuid, Permissions.FLY));
        verifyNoInteractions(data);
    }

    @Test void subcommandsInheritOnlyTheirOwnAncestorsAndUseTheMostSpecificDecision() {
        when(data.checkPermission(CommandGate.node("crime.unstuck"))).thenReturn(Tristate.TRUE);
        assertTrue(service.hasCommand(uuid, "crime", "crime.unstuck"));
        assertTrue(service.hasCommand(uuid, "crime", "crime.unstuck.cancel"));
        assertFalse(service.hasCommand(uuid, "crime", "crime"));
        assertFalse(service.hasCommand(uuid, "crime", "crime.reload"));
        when(data.checkPermission(CommandGate.node("crime"))).thenReturn(Tristate.TRUE);
        assertTrue(service.hasCommand(uuid, "crime", "crime.reload"));
        when(data.checkPermission(CommandGate.node("crime.reload"))).thenReturn(Tristate.FALSE);
        assertFalse(service.hasCommand(uuid, "crime", "crime.reload"));
        when(data.checkPermission(CommandGate.node("crime"))).thenReturn(Tristate.FALSE);
        assertTrue(service.hasCommand(uuid, "crime", "crime.unstuck"));
        when(data.checkPermission(CommandGate.node("crime.unstuck.cancel"))).thenReturn(Tristate.FALSE);
        assertFalse(service.hasCommand(uuid, "crime", "crime.unstuck.cancel"));
    }

    @Test void subcommandsUseTheRegisteredRootForModOwnershipAndFailClosedOnMissingContext() {
        service = new PermissionService(() -> api, root -> root.equals("worldedit:tool.name") ? "worldedit" : null);
        when(data.checkPermission(CommandGate.modNode("worldedit"))).thenReturn(Tristate.TRUE);
        assertTrue(service.hasCommand(uuid, "worldedit:tool.name", "worldedit:tool.name.brush.sphere"));
        when(data.checkPermission(CommandGate.node("worldedit:tool.name.brush"))).thenReturn(Tristate.FALSE);
        assertFalse(service.hasCommand(uuid, "worldedit:tool.name", "worldedit:tool.name.brush.sphere"));
        assertFalse(service.hasCommand(uuid, "worldedit:tool.name", "unrelated.brush"));
        when(api.getContextManager().getQueryOptions(user)).thenReturn(Optional.empty());
        assertFalse(service.hasCommand(uuid, "worldedit:tool.name", "worldedit:tool.name.other"));
    }

    @Test void unavailableProviderDeniesAccess() {
        var unavailable = new PermissionService(() -> { throw new IllegalStateException("Not loaded"); });
        assertFalse(unavailable.has(uuid, Permissions.FLY));
    }

    @Test void permissionRevocationUsesCurrentCacheWithoutReloadingUser() {
        when(data.checkPermission(Permissions.FLY)).thenReturn(Tristate.TRUE, Tristate.FALSE);
        assertTrue(service.has(uuid, Permissions.FLY));
        assertFalse(service.has(uuid, Permissions.FLY));
        verify(api.getUserManager(), never()).loadUser(any(UUID.class));
    }

    @Test void othersPermissionIsSeparateFromSelfPermission() {
        when(data.checkPermission(Permissions.FLY)).thenReturn(Tristate.TRUE);
        when(data.checkPermission(Permissions.others(Permissions.FLY))).thenReturn(Tristate.UNDEFINED);
        assertTrue(service.has(uuid, Permissions.FLY));
        assertFalse(service.has(uuid, Permissions.others(Permissions.FLY)));
    }

    @Test void afkUsesProviderResolvedDenialAndRechecksChanges() {
        when(data.checkPermission(Permissions.AFK_EXEMPT)).thenReturn(Tristate.TRUE, Tristate.FALSE, Tristate.UNDEFINED);
        assertEquals(Optional.of(true), service.decision(uuid, Permissions.AFK_EXEMPT));
        assertEquals(Optional.of(false), service.decision(uuid, Permissions.AFK_EXEMPT));
        assertEquals(Optional.of(false), service.decision(uuid, Permissions.AFK_EXEMPT));
        when(api.getContextManager().getQueryOptions(user)).thenReturn(Optional.empty());
        assertEquals(Optional.empty(), service.decision(uuid, Permissions.AFK_EXEMPT));
    }
    @Test void metadataUsesCurrentOnlineContextAndResolvedInheritedValue(){
        var player=mock(net.minecraft.server.level.ServerPlayer.class);when(player.getUUID()).thenReturn(uuid);
        when(user.getCachedData().getMetaData(options).getMetaValue("feed-cooldown-seconds")).thenReturn("600","60");
        assertEquals(Optional.of("600"),service.meta(player,"feed-cooldown-seconds"));assertEquals(Optional.of("60"),service.meta(player,"feed-cooldown-seconds"));
        when(api.getContextManager().getQueryOptions(user)).thenReturn(Optional.empty());assertTrue(service.meta(player,"feed-cooldown-seconds").isEmpty());
        verify(api.getUserManager(),never()).loadUser(any(UUID.class));
    }
    @Test void tabPriorityUsesHighestApplicableInheritedWeightBeforePrefixPriority(){
        var player=mock(net.minecraft.server.level.ServerPlayer.class);when(player.getUUID()).thenReturn(uuid);
        var low=mock(net.luckperms.api.model.group.Group.class);var high=mock(net.luckperms.api.model.group.Group.class);
        when(low.getWeight()).thenReturn(java.util.OptionalInt.of(10));when(high.getWeight()).thenReturn(java.util.OptionalInt.of(100));when(user.getInheritedGroups(options)).thenReturn(java.util.List.of(low,high));
        assertEquals(100,service.tabPriority(player));when(user.getInheritedGroups(options)).thenReturn(java.util.List.of(low));assertEquals(10,service.tabPriority(player));
        verify(user.getCachedData().getMetaData(options),never()).getPrefixes();verify(api.getUserManager(),never()).loadUser(any(UUID.class));
    }
    @Test void tabPriorityFallsBackToHighestPrefixPriorityWhenNoGroupHasWeight(){
        var player=mock(net.minecraft.server.level.ServerPlayer.class);when(player.getUUID()).thenReturn(uuid);when(user.getInheritedGroups(options)).thenReturn(java.util.List.of());
        var prefixes=new java.util.TreeMap<Integer,String>();prefixes.put(5,"[Player]");prefixes.put(80,"[Staff]");when(user.getCachedData().getMetaData(options).getPrefixes()).thenReturn(prefixes);
        assertEquals(80,service.tabPriority(player));prefixes.clear();assertEquals(0,service.tabPriority(player));
    }
    @Test void tabPriorityDoesNotUseGlobalGroupsWhenOnlineContextIsUnavailable(){
        var player=mock(net.minecraft.server.level.ServerPlayer.class);when(player.getUUID()).thenReturn(uuid);when(api.getContextManager().getQueryOptions(user)).thenReturn(Optional.empty());
        assertEquals(0,service.tabPriority(player));verify(user,never()).getInheritedGroups(any());
        assertEquals(0,new PermissionService(()->{throw new IllegalStateException("offline");}).tabPriority(player));
    }
}
