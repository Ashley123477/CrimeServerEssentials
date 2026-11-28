package uk.co.crimecraft.crimeserveressentials.permission;

import java.util.function.Function;
import net.luckperms.api.cacheddata.CachedPermissionData;
import net.luckperms.api.util.Tristate;

/** Resolve the most specific command decision, then its parents and owning mod's bundle. */
final class CommandPermissionGrants {
    private CommandPermissionGrants() {}

    static boolean allowed(CachedPermissionData data,String root,Function<String,String> owner) {
        return allowed(data, root, root, owner);
    }

    static boolean allowed(CachedPermissionData data, String root, String path, Function<String,String> owner) {
        // Most-specific resolved decision wins; undefined children inherit their parent grant.
        for (String current = path; ; current = current.substring(0, current.lastIndexOf('.'))) {
            var direct = data.checkPermission(CommandGate.node(current));
            if (direct != Tristate.UNDEFINED) return direct == Tristate.TRUE;
            if (current.equals(root)) break;
        }
        String mod=owner.apply(root);
        return mod!=null&&data.checkPermission(CommandGate.modNode(mod))==Tristate.TRUE;
    }
}
