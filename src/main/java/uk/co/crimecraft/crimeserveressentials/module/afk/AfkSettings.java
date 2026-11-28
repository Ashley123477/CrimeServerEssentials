package uk.co.crimecraft.crimeserveressentials.module.afk;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;

public record AfkSettings(boolean enabled, int idleTimeoutMinutes, int warningBeforeSeconds,
                          String warningMessage, String kickMessage) {
    public AfkSettings {
        if (idleTimeoutMinutes < 1 || idleTimeoutMinutes > 10080 || warningBeforeSeconds < 0
                || warningBeforeSeconds > 604800 || warningMessage == null || kickMessage == null)
            throw new IllegalArgumentException("Invalid AFK settings: timeout must be 1–10080 minutes; warning 0–604800 seconds; messages must be strings.");
    }

    public long timeoutNanos() { return TimeUnit.MINUTES.toNanos(idleTimeoutMinutes); }
    public long warningNanos() {
        return Math.min(TimeUnit.SECONDS.toNanos(warningBeforeSeconds), timeoutNanos() - TimeUnit.SECONDS.toNanos(1));
    }

    public static AfkSettings configured() {
        return new AfkSettings(EssentialsConfig.AFK_ENABLED.get(), EssentialsConfig.AFK_TIMEOUT.get(),
                EssentialsConfig.AFK_WARNING_SECONDS.get(), EssentialsConfig.AFK_WARNING_MESSAGE.get(),
                EssentialsConfig.AFK_KICK_MESSAGE.get());
    }

    /** Read only; never save or rewrite the config or server.properties. */
    public static AfkSettings read(Path path) {
        try (var file = CommentedFileConfig.of(path)) {
            file.load();
            Object enabled = file.get("afk.enabled");
            Object timeout = file.get("afk.idleTimeoutMinutes");
            Object warning = file.get("afk.warningBeforeSeconds");
            Object warningMessage = file.get("afk.warningMessage");
            Object kickMessage = file.get("afk.kickMessage");
            if (!(enabled instanceof Boolean e) || !(timeout instanceof Integer t)
                    || !(warning instanceof Integer w) || !(warningMessage instanceof String wm)
                    || !(kickMessage instanceof String km))
                throw new IllegalArgumentException("All five [afk] settings are required with the documented types.");
            return new AfkSettings(e, t, w, wm, km);
        }
    }
}
