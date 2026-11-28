package uk.co.crimecraft.crimeserveressentials;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class EssentialsConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue UTILITIES_ENABLED;
    public static final ModConfigSpec.BooleanValue CHAT_ENABLED;
    public static final ModConfigSpec.BooleanValue AUDIT_ENABLED;
    public static final ModConfigSpec.BooleanValue SNAPSHOTS_ENABLED;
    public static final ModConfigSpec.BooleanValue SNAPSHOT_DEATH, SNAPSHOT_CLEAR, HEALTH_ALERTS;
    public static final ModConfigSpec.IntValue SNAPSHOT_DEATH_COOLDOWN, HEALTH_DISK_MIB;
    public static final ModConfigSpec.BooleanValue AUDIT_NATURAL;
    public static final ModConfigSpec.BooleanValue AUDIT_BLOCK_ENTITIES;
    public static final ModConfigSpec.IntValue AUDIT_QUEUE;
    public static final ModConfigSpec.IntValue AUDIT_BUFFER_MIB;
    public static final ModConfigSpec.IntValue AUDIT_ROLLBACK_LIMIT;
    public static final ModConfigSpec.IntValue AUDIT_ENTITY_INTERVAL;
    public static final ModConfigSpec.BooleanValue ALTS_ENABLED;
    public static final ModConfigSpec.IntValue ALTS_RETENTION_DAYS;
    public static final ModConfigSpec.IntValue ALTS_COOLDOWN_MINUTES;
    public static final ModConfigSpec.BooleanValue AFK_ENABLED;
    public static final ModConfigSpec.IntValue AFK_TIMEOUT;
    public static final ModConfigSpec.IntValue AFK_WARNING_SECONDS;
    public static final ModConfigSpec.ConfigValue<String> AFK_WARNING_MESSAGE;
    public static final ModConfigSpec.ConfigValue<String> AFK_KICK_MESSAGE;
    public static final ModConfigSpec.ConfigValue<String> DISCORD_URL;
    public static final ModConfigSpec.IntValue FEED_COOLDOWN_SECONDS;
    public static final ModConfigSpec.IntValue SPAWN_MOB_LIMIT;
    public static final ModConfigSpec.BooleanValue RESTRICTION_EXPIRY_NOTICES;
    public static final ModConfigSpec.BooleanValue DISCLAIMER_ENABLED;
    public static final ModConfigSpec.IntValue DISCLAIMER_REVISION;
    public static final ModConfigSpec.ConfigValue<String> DISCLAIMER_TITLE, DISCLAIMER_TEXT, DISCLAIMER_URL;
    public static final ModConfigSpec.BooleanValue TAB_LIST_ENABLED, MIGRATE_PLAYER_DATA;
    public static final ModConfigSpec.ConfigValue<String> TAB_SERVER_NAME, TAB_SUBTITLE, TAB_FOOTER;
    public static final ModConfigSpec.BooleanValue SERVER_LIST_ENABLED;
    public static final ModConfigSpec.ConfigValue<String> SERVER_LIST_LINE_ONE, SERVER_LIST_LINE_TWO;

    static {
        var builder = new ModConfigSpec.Builder();
        builder.comment("Module switches take effect after restarting the server.").push("modules");
        UTILITIES_ENABLED = builder.comment("Enable the Essentials module: utility commands and AFK. Legacy key retained for compatibility.")
                .define("utilities", true);
        CHAT_ENABLED = builder.comment("Enable formatted chat, nicknames and the tags GUI.")
                .define("chat", true);
        ALTS_ENABLED = builder.comment("Enable possible-alt history and private alerts. Behind a proxy, verify trusted real-address forwarding before enabling.")
                .define("alts", true);
        AUDIT_ENABLED = builder.comment("Enable persistent audit and guarded block rollback.").define("audit", true);
        SNAPSHOTS_ENABLED = builder.comment("Compressed changed-only inventory snapshots every 15 minutes; retained for 90 days.").define("snapshots", true);
        DISCLAIMER_ENABLED = builder.comment("Enable mandatory first-join disclaimer for everyone without disclaimer.bypass.").define("disclaimer", true);
        builder.pop();
        builder.push("essentials");
        MIGRATE_PLAYER_DATA = builder.comment("Upgrade old saved player data before login using Minecraft's data fixer. Original files are retained in world/crimeserveressentials/playerdata-backups. Takes effect at startup.").define("migratePlayerDataOnStartup",true);
        DISCORD_URL = builder.comment("Discord invite URL shown by /discord; empty disables the link.").define("discordInvite", "");
        SPAWN_MOB_LIMIT = builder.comment("Maximum requested entities per /spawnmob command, including all entries in passenger stacks.").defineInRange("spawnMobLimit",100,1,1000);
        FEED_COOLDOWN_SECONDS = builder.comment("Fallback /feed cooldown in seconds when LuckPerms feed-cooldown-seconds metadata is absent; staff can bypass with feed.cooldown.bypass. 0 disables the timer. Survives reconnects and normal restarts.").defineInRange("feedCooldownSeconds",300,0,604800);
        RESTRICTION_EXPIRY_NOTICES = builder.comment("Notify affected players and online authorised issuers when timed mutes/freezes expire.").define("restrictionExpiryNotices",true);
        builder.pop();
        builder.comment("Minecraft Multiplayer server entry. Apply edits with /cse reload, then refresh the Multiplayer list.").push("serverlist");
        SERVER_LIST_ENABLED = builder.comment("Override the server.properties MOTD. False restores the native MOTD.").define("enabled", true);
        SERVER_LIST_LINE_ONE = builder.comment("First MOTD line; supports & colour/format codes and &#RRGGBB. Maximum 256 characters; no line breaks.")
                .define("line1", "&#00b88c&lCalemi & Kray's Organized Crime", uk.co.crimecraft.crimeserveressentials.presentation.ServerListService::validLine);
        SERVER_LIST_LINE_TWO = builder.comment("Second MOTD line; formatting starts fresh. Maximum 256 characters; no line breaks.")
                .define("line2", "&7Your city. Your story.", uk.co.crimecraft.crimeserveressentials.presentation.ServerListService::validLine);
        builder.pop();
        builder.push("tablist");
        TAB_LIST_ENABLED = builder.comment("Style the vanilla tab list with current LuckPerms prefixes, unlocked selected tags, online count and server information.").define("enabled",true);
        TAB_SERVER_NAME = builder.define("serverName","&#00b88cCalemi & Kray's Organized Crime",v->v instanceof String s&&s.length()<=128);
        TAB_SUBTITLE = builder.define("subtitle","Your city. Your story.",v->v instanceof String s&&s.length()<=128);
        TAB_FOOTER = builder.define("footer","Respect the rules • Enjoy the city",v->v instanceof String s&&s.length()<=256);
        builder.pop();
        builder.push("disclaimer");
        DISCLAIMER_REVISION = builder.comment("Increase when the external disclaimer changes to require acknowledgement again. Text/title/link edits also invalidate previous acknowledgements.").defineInRange("revision", 1, 1, Integer.MAX_VALUE);
        DISCLAIMER_TITLE = builder.define("title", "Welcome to Organized Crime");
        DISCLAIMER_TEXT = builder.comment("Complete plain-text disclaimer, maximum 8192 characters. Must be supplied before enabling the module; no webpage is fetched by the mod.")
                .define("text", uk.co.crimecraft.crimeserveressentials.module.disclaimer.DisclaimerSettings.DEFAULT_TEXT);
        DISCLAIMER_URL = builder.comment("Optional HTTPS link from the introductory quest. Empty disables the external link.")
                .define("url", "https://organizedcrime.notion.site/Disclaimer-f1a87bfc38354ea98a4fc3e4fa27f890?pvs=4");
        builder.pop();
        builder.push("audit");
        AUDIT_NATURAL = builder.comment("Record unattributed block type changes. Natural property-only changes are ignored.").define("naturalBlockChanges", true);
        AUDIT_BLOCK_ENTITIES = builder.comment("Allow block-entity rollback. May duplicate inventories or affect multiblocks; false is recommended. CEconomy blocks are always excluded.").define("allowBlockEntityRollback", false);
        AUDIT_QUEUE = builder.defineInRange("queueCapacity", 20000, 100, 1000000);
        AUDIT_BUFFER_MIB = builder.comment("Estimated pending audit string/record memory across tick staging and queued writes. Takes effect at startup; rejected events raise health failures.").defineInRange("bufferMiB", 64, 1, 1024);
        AUDIT_ROLLBACK_LIMIT = builder.comment("Oversized rollback queries are rejected, never truncated.").defineInRange("rollbackRecordLimit", 2000, 1, 20000);
        AUDIT_ENTITY_INTERVAL = builder.comment("Dirty modded block entities are sampled at this interval; menu and money transactions are recorded individually.").defineInRange("blockEntitySampleTicks", 20, 1, 1200);
        builder.pop();
        builder.push("snapshots");
        SNAPSHOT_DEATH = builder.comment("Capture inventory before death drops; does not cancel death or prevent item loss.").define("beforeDeath", true);
        SNAPSHOT_CLEAR = builder.comment("Require a committed inventory backup before /clearinventory. A failed backup cancels the clear.").define("beforeClearInventory", true);
        SNAPSHOT_DEATH_COOLDOWN = builder.comment("Minimum seconds between death snapshots per player; clear/restore safety backups are never skipped by this cooldown.").defineInRange("deathCooldownSeconds", 30, 0, 3600);
        builder.pop();
        builder.push("health");
        HEALTH_ALERTS = builder.comment("Privately alert players with doctor.alerts on failures, recovery and every five minutes while unhealthy.").define("alerts", true);
        HEALTH_DISK_MIB = builder.comment("Warn when usable space on the world volume is below this many MiB.").defineInRange("minimumFreeDiskMiB", 1024, 1, 1048576);
        builder.pop();
        builder.push("alts");
        ALTS_RETENTION_DAYS = builder.comment("Delete connection evidence, inactive pairings and their reviews after this many days.")
                .defineInRange("retentionDays", 90, 1, 3650);
        ALTS_COOLDOWN_MINUTES = builder.comment("Minimum minutes between repeated alerts for the same pairing. New pairings alert immediately.")
                .defineInRange("alertCooldownMinutes", 60, 1, 10080);
        builder.pop();
        builder.comment("Permission-based AFK kicking. Set player-idle-timeout=0 in server.properties.",
                "Part of the Essentials module. Apply edits with /csessentials reload; all online players receive a fresh timeout.").push("afk");
        AFK_ENABLED = builder.define("enabled", false);
        AFK_TIMEOUT = builder.defineInRange("idleTimeoutMinutes", 15, 1, 10080);
        AFK_WARNING_SECONDS = builder.comment("Seconds before the deadline; 0 disables warnings. Clamped below the timeout.")
                .defineInRange("warningBeforeSeconds", 60, 0, 604800);
        AFK_WARNING_MESSAGE = builder.comment("Plain text placeholders: {player}, {idle_minutes}, {remaining_seconds}.")
                .define("warningMessage", "You are idle. Move or interact within {remaining_seconds} seconds to avoid being kicked.");
        AFK_KICK_MESSAGE = builder.define("kickMessage", "Kicked for being idle for {idle_minutes} minutes.");
        builder.pop();
        SPEC = builder.build();
    }

    private EssentialsConfig() {}
}
