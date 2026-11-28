package uk.co.crimecraft.crimeserveressentials.permission;

import java.util.Optional;
import java.util.UUID;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.cacheddata.CachedPermissionData;
import net.luckperms.api.context.ImmutableContextSet;
import net.luckperms.api.model.data.DataMutateResult;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.types.PermissionNode;
import net.luckperms.api.query.QueryOptions;
import net.luckperms.api.util.Tristate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NativeCommandBridgeTest {
    private final UUID uuid = UUID.randomUUID();
    private LuckPerms api;
    private User user;
    private CachedPermissionData data;
    private PermissionNode node;
    private PermissionNode.Builder builder;
    private NativeCommandBridge bridge;
    private QueryOptions options;

    @BeforeEach void setup() {
        api = mock(LuckPerms.class, RETURNS_DEEP_STUBS);
        user = mock(User.class, RETURNS_DEEP_STUBS);
        data = mock(CachedPermissionData.class);
        options = mock(QueryOptions.class);
        when(options.context()).thenReturn(mock(ImmutableContextSet.class));
        when(api.getUserManager().getUser(uuid)).thenReturn(user);
        when(api.getContextManager().getQueryOptions(user)).thenReturn(Optional.of(options));
        when(user.getCachedData().getPermissionData(options)).thenReturn(data);
        when(data.checkPermission(anyString())).thenReturn(Tristate.UNDEFINED);
        builder = mock(PermissionNode.Builder.class, RETURNS_SELF);
        node = mock(PermissionNode.class);
        when(api.getNodeBuilderRegistry().forPermission()).thenReturn(builder);
        when(builder.build()).thenReturn(node);
        when(user.transientData().add(node)).thenReturn(DataMutateResult.SUCCESS);
        bridge = new NativeCommandBridge(() -> api);
        bridge.start();
    }

    @Test void noCommandGrantNeverSuppliesNativePermissions() {
        bridge.update(uuid);
        verify(user.transientData(), never()).add(any());
        verify(api.getNodeBuilderRegistry(), never()).forPermission();
    }

    @Test void rootGrantSuppliesContextualTransientLuckPermsAuthorityWithoutSavingUser() {
        when(data.checkPermission(CommandGate.node("luckperms"))).thenReturn(Tristate.TRUE);
        bridge.update(uuid);
        bridge.update(uuid);
        verify(builder, times(2)).permission("luckperms.*");
        verify(builder, times(2)).withContext(options.context());
        verify(builder, times(2)).withContext("cse-command-authority", "true");
        verify(user.transientData()).add(node);
        verify(user, never()).data();
        verify(api.getUserManager(), never()).saveUser(any());
    }

    @Test void aliasGrantWorksAndRevocationRemovesOnlyTheOwnedTransientNode() {
        when(data.checkPermission(CommandGate.node("lp"))).thenReturn(Tristate.TRUE);
        bridge.update(uuid);
        when(data.checkPermission(CommandGate.node("lp"))).thenReturn(Tristate.FALSE);
        bridge.update(uuid);
        verify(user.transientData()).remove(node);
        verify(user.transientData(), never()).clear();
        verify(user, never()).data();
    }

    @Test void missingOnlineContextReleasesAuthorityAndShutdownUnregistersTheCalculator() {
        when(data.checkPermission(CommandGate.node("luckperms"))).thenReturn(Tristate.TRUE);
        bridge.update(uuid);
        when(api.getContextManager().getQueryOptions(user)).thenReturn(Optional.empty());
        bridge.update(uuid);
        verify(user.transientData()).remove(node);
        bridge.close();
        verify(api.getContextManager()).unregisterCalculator(any());
    }

    @Test void anEquivalentGrantOwnedElsewhereIsNeverRemovedByTheBridge() {
        when(data.checkPermission(CommandGate.node("luckperms"))).thenReturn(Tristate.TRUE);
        when(user.transientData().add(node)).thenReturn(DataMutateResult.FAIL_ALREADY_HAS);
        bridge.update(uuid);
        bridge.release(uuid);
        bridge.close();
        verify(user.transientData(), never()).remove(any());
    }

    @Test void luckPermsModBundleSuppliesTheNativeBridgeAndHonorsAliasDenials() {
        bridge.close();
        bridge=new NativeCommandBridge(()->api,root->"luckperms");
        bridge.start();
        when(data.checkPermission(CommandGate.modNode("luckperms"))).thenReturn(Tristate.TRUE);
        bridge.update(uuid);
        verify(user.transientData()).add(node);
        for(String root:java.util.List.of("luckperms","lp","perm","perms","permission","permissions"))
            when(data.checkPermission(CommandGate.node(root))).thenReturn(Tristate.FALSE);
        bridge.update(uuid);
        verify(user.transientData()).remove(node);
    }
}
