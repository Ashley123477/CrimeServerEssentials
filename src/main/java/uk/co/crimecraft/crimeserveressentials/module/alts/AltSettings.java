package uk.co.crimecraft.crimeserveressentials.module.alts;

import java.nio.file.Path;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import uk.co.crimecraft.crimeserveressentials.EssentialsConfig;

public record AltSettings(int retentionDays, int cooldownMinutes) {
    public AltSettings {
        if (retentionDays < 1 || retentionDays > 3650 || cooldownMinutes < 1 || cooldownMinutes > 10080)
            throw new IllegalArgumentException("Invalid alt settings: retentionDays must be 1–3650; alertCooldownMinutes 1–10080.");
    }
    public static AltSettings configured() {
        return new AltSettings(EssentialsConfig.ALTS_RETENTION_DAYS.get(), EssentialsConfig.ALTS_COOLDOWN_MINUTES.get());
    }
    public static AltSettings read(Path path) {
        try (var file = CommentedFileConfig.of(path)) {
            file.load();
            Object days = file.get("alts.retentionDays"), minutes = file.get("alts.alertCooldownMinutes");
            if (!(days instanceof Integer d) || !(minutes instanceof Integer m))
                throw new IllegalArgumentException("Both [alts] retentionDays and alertCooldownMinutes must be integers.");
            return new AltSettings(d, m);
        }
    }
    public long cutoff(long now) { return now - java.util.concurrent.TimeUnit.DAYS.toMillis(retentionDays); }
    public long cooldownMillis() { return java.util.concurrent.TimeUnit.MINUTES.toMillis(cooldownMinutes); }
}
