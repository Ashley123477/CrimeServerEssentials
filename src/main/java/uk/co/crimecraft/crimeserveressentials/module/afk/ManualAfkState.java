package uk.co.crimecraft.crimeserveressentials.module.afk;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Toggle and announcement budgets survive returning from AFK. All access is on the server thread. */
public final class ManualAfkState {
    public static final long COOLDOWN = 5_000_000_000L;
    private final Set<UUID> away = new HashSet<>();
    private final Map<UUID, Long> toggles = new HashMap<>(), announcements = new HashMap<>();
    public record Change(boolean accepted, boolean away, boolean announce) {}
    public boolean isAway(UUID player) { return away.contains(player); }
    public Change toggle(UUID player, long now) {
        Long last = toggles.get(player);
        if (last != null && now - last < COOLDOWN) return new Change(false, isAway(player), false);
        toggles.put(player, now);
        boolean next = !away.remove(player);
        if (next) away.add(player);
        return new Change(true, next, announce(player, now));
    }
    public Change activity(UUID player, long now) {
        return away.remove(player) ? new Change(true, false, announce(player, now)) : new Change(false, false, false);
    }
    private boolean announce(UUID player, long now) {
        Long last = announcements.get(player);
        if (last != null && now - last < COOLDOWN) return false;
        announcements.put(player, now);
        return true;
    }
    public void remove(UUID player) { away.remove(player); toggles.remove(player); announcements.remove(player); }
    public void clear() { away.clear(); toggles.clear(); announcements.clear(); }
}
