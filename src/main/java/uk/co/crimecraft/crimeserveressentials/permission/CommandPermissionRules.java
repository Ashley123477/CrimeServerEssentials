package uk.co.crimecraft.crimeserveressentials.permission;

import java.util.List;

/** Command authority is distinct from tag ownership, visual features and target protections. */
final class CommandPermissionRules {
    private CommandPermissionRules() {}

    static List<String> roots(String node) {
        if (!node.startsWith(Permissions.PREFIX) || protectedFeature(node)) return List.of();
        String suffix = node.substring(Permissions.PREFIX.length());
        if (suffix.startsWith("command.")) return List.of();
        if (suffix.startsWith("gamemode.")) return switch (suffix.split("\\.")[1]) {
            case "creative" -> List.of("gmc");
            case "survival" -> List.of("gms");
            case "adventure" -> List.of("gma");
            case "spectator" -> List.of("gmsp");
            default -> List.of();
        };
        if (suffix.startsWith("time.")) return List.of(suffix.substring(5));
        if (suffix.equals("reload") || suffix.equals("doctor")) return List.of("csessentials", "cse");
        if (suffix.equals("licence.admin")) return List.of("cslicence");
        if (suffix.startsWith("audit.")) return List.of("csaudit");
        if (suffix.startsWith("dossier.notes")) return List.of("staffnote", "dossier", "punishments");
        if (suffix.startsWith("warnings")) return List.of("warnings", "dossier", "punishments");
        if (suffix.equals("disclaimer.reset")) return List.of("disclaimerreset");
        String base = suffix.split("\\.", 2)[0];
        if (base.equals("msg")) return List.of("msg", "tell", "w", "reply", "r");
        if (base.equals("reply")) return List.of("reply", "r");
        if (base.equals("ignore")) return List.of("ignore", "unignore");
        if (base.equals("mute")) return List.of("mute", "unmute");
        if (base.equals("freeze")) return List.of("freeze", "unfreeze");
        if (base.equals("disposal")) return List.of("disposal", "trash");
        if (base.equals("banip")) return List.of("banip", "ban-ip");
        if (base.equals("lag")) return List.of("lag", "gc");
        return List.of(suffix.split("\\.", 2)[0]);
    }

    /** A command's own legacy node (`heal`, `gamemode.creative`, `time.day`), as opposed to a sub-permission. */
    static boolean baseNode(String node) {
        if (!node.startsWith(Permissions.PREFIX)) return false;
        String[] parts = node.substring(Permissions.PREFIX.length()).split("\\.");
        if (parts.length == 1) return true;
        return parts.length == 2 && (parts[0].equals("gamemode") || parts[0].equals("time"));
    }

    static boolean protectedFeature(String node) {
        return node.endsWith(".exempt") || node.endsWith(".bypass")
                || node.startsWith(Permissions.PREFIX + "chat.")
                || node.startsWith(Permissions.PREFIX + "nametag.")
                || node.equals(Permissions.NICK_COLOR) || node.equals(Permissions.NICK_FORMAT)
                || node.equals(Permissions.PREFIX + "vanish.see")
                || node.equals(Permissions.PREFIX + "alts.notify") || node.equals(Permissions.PREFIX + "doctor.alerts")
                || node.startsWith(Permissions.PREFIX + "tags.") && !node.equals(Permissions.TAGS_SEARCH);
    }
}
