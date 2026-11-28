package uk.co.crimecraft.crimeserveressentials.permission;

import java.util.UUID;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.node.types.InheritanceNode;
import net.luckperms.api.node.types.PermissionNode;
import net.luckperms.api.query.QueryOptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Disabled;
import static org.junit.jupiter.api.Assertions.*;

/** Exercise the installed provider's inheritance engine rather than mocking its result. */
class AfkLuckPermsTest {
    @Disabled("NeoForge JUnit loads mods without firing server startup; LuckPermsProvider is not registered. Run in a started test server.")
    @Test void personalDenialOverridesInheritedExemptionInInstalledLuckPerms() {
        var api = LuckPermsProvider.get();
        var groupName = "afktest" + UUID.randomUUID().toString().replace("-", "");
        var group = api.getGroupManager().createAndLoadGroup(groupName).join();
        var user = api.getUserManager().loadUser(UUID.randomUUID()).join();
        var inherited = InheritanceNode.builder(groupName).build();
        var grant = PermissionNode.builder(Permissions.AFK_EXEMPT).value(true).build();
        var denial = PermissionNode.builder(Permissions.AFK_EXEMPT).value(false).build();
        try {
            group.data().add(grant);
            user.data().add(inherited);
            user.getCachedData().invalidate();
            assertTrue(user.getCachedData().getPermissionData(QueryOptions.nonContextual()).checkPermission(Permissions.AFK_EXEMPT).asBoolean());
            user.data().add(denial);
            user.getCachedData().invalidate();
            assertFalse(user.getCachedData().getPermissionData(QueryOptions.nonContextual()).checkPermission(Permissions.AFK_EXEMPT).asBoolean());
            user.data().remove(denial);
            user.getCachedData().invalidate();
            assertTrue(user.getCachedData().getPermissionData(QueryOptions.nonContextual()).checkPermission(Permissions.AFK_EXEMPT).asBoolean());
        } finally {
            user.data().remove(inherited);
            user.data().remove(denial);
            api.getGroupManager().deleteGroup(group).join();
            api.getUserManager().cleanupUser(user);
        }
    }
}
