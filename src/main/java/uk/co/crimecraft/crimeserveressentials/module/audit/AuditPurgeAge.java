package uk.co.crimecraft.crimeserveressentials.module.audit;

import java.time.*;

final class AuditPurgeAge {
    private AuditPurgeAge() {}
    static long cutoff(String age, Instant now) {
        var date = now.atZone(ZoneOffset.UTC);
        return switch (age) {
            case "7d" -> date.minusDays(7).toInstant().toEpochMilli();
            case "1m" -> date.minusMonths(1).toInstant().toEpochMilli();
            case "6m" -> date.minusMonths(6).toInstant().toEpochMilli();
            case "1y" -> date.minusYears(1).toInstant().toEpochMilli();
            default -> throw new IllegalArgumentException("Use 7d, 1m, 6m or 1y (m means calendar months)");
        };
    }
}
