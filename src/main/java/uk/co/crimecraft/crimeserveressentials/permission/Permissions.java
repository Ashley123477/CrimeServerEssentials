package uk.co.crimecraft.crimeserveressentials.permission;

public final class Permissions {
    public static final String PREFIX = "crimeserveressentials.";
    public static final String FLY = PREFIX + "fly";
    public static final String SPEED_FLY = PREFIX + "speed.fly";
    public static final String SPEED_WALK = PREFIX + "speed.walk";
    public static final String HEAL = PREFIX + "heal";
    public static final String FEED = PREFIX + "feed";
    public static final String REPAIR = PREFIX + "repair";
    public static final String TIME_DAY = PREFIX + "time.day";
    public static final String TIME_NIGHT = PREFIX + "time.night";
    public static final String TIME_MIDNIGHT = PREFIX + "time.midnight";
    public static final String TIME_NOON = PREFIX + "time.noon";
    public static final String CHAT_COLOR = PREFIX + "chat.color";
    public static final String CHAT_FORMAT = PREFIX + "chat.format";
    public static final String NICK = PREFIX + "nick";
    public static final String NICK_COLOR = PREFIX + "nick.color";
    public static final String NICK_FORMAT = PREFIX + "nick.format";
    public static final String TAGS = PREFIX + "tags";
    public static final String TAGS_SEARCH = PREFIX + "tags.search";
    public static final String AFK_EXEMPT = PREFIX + "afk.exempt";
    public static final String AFK = PREFIX + "afk";
    public static final String NAMETAG_PREFIX = PREFIX + "nametag.prefix";
    public static final String ANVIL = PREFIX + "anvil";
    public static final String WORKBENCH = PREFIX + "workbench";
    public static final String FURNACE = PREFIX + "furnace";
    public static final String BURN = PREFIX + "burn";
    public static final String SPAWN_MOB = PREFIX + "spawnmob";
    public static final String SPAWN_MOB_STACK = PREFIX + "spawnmob.stack";
    public static final String INVSEE = PREFIX + "invsee";
    public static final String INVSEE_OFFLINE = PREFIX + "invsee.offline";
    public static final String INVSEE_CURIOS = PREFIX + "invsee.curios";
    public static final String INVSEE_EDIT = PREFIX + "invsee.edit";
    public static final String ENDERCHEST_EDIT = PREFIX + "enderchest.others.edit";
    public static final String ENDERCHEST_OFFLINE = PREFIX + "enderchest.others.offline";
    public static final String ENDERCHEST = PREFIX + "enderchest";
    public static final String BROADCAST = PREFIX + "broadcast";
    public static final String BROADCAST_SCREEN = PREFIX + "broadcast.screen";
    public static String gamemode(net.minecraft.world.level.GameType type) { return PREFIX + "gamemode." + type.getName(); }
    public static final String RELOAD = PREFIX + "reload";
    public static final String ALTS_NOTIFY = PREFIX + "alts.notify";
    public static final String ALTS_VIEW = PREFIX + "alts.view";
    public static final String ALTS_REVIEW = PREFIX + "alts.review";

    public static String tag(String id) { return PREFIX + "tags." + id; }

    public static String others(String node) { return node + ".others"; }

    private Permissions() {}
}
