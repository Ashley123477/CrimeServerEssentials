package uk.co.crimecraft.crimeserveressentials.module.afk;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/** Session-only timestamps from System.nanoTime, never persisted or compared to wall time. */
public final class AfkTracker {
    public enum Action { NONE, WARN, KICK }
    private static final class Session {
        long lastActivity;
        boolean warned;
        long lateWarningAt;
        boolean lateWarning;
        Session(long now) { lastActivity = now; }
    }
    private final Map<UUID, Session> sessions = new HashMap<>();
    private final LongSupplier clock;
    public AfkTracker(LongSupplier clock) { this.clock = clock; }
    public void login(UUID id) { sessions.put(id, new Session(clock.getAsLong())); }
    public void logout(UUID id) { sessions.remove(id); }
    public void clear() { sessions.clear(); }
    public void resetAll() { sessions.replaceAll((id, old) -> new Session(clock.getAsLong())); }
    public void activity(UUID id) {
        if (sessions.containsKey(id)) login(id);
    }
    public long idleNanos(UUID id) {
        var session = sessions.get(id);
        return session == null ? 0 : Math.max(0, clock.getAsLong() - session.lastActivity);
    }
    public long remainingNanos(UUID id, AfkSettings settings) {
        var session = sessions.get(id);
        if (session != null && session.lateWarning)
            return Math.max(0, settings.warningNanos() - (clock.getAsLong() - session.lateWarningAt));
        return Math.max(0, settings.timeoutNanos() - idleNanos(id));
    }
    public Action evaluate(UUID id, AfkSettings settings, boolean exempt) {
        if (!settings.enabled()) return Action.NONE;
        var session = sessions.get(id);
        if (session == null) { login(id); return Action.NONE; }
        if (exempt) { session.warned = false; session.lateWarning = false; return Action.NONE; }
        long idle = idleNanos(id);
        // Guarantee a warning opportunity even if a long tick/pause crosses both thresholds.
        if (settings.warningBeforeSeconds() > 0 && !session.warned
                && idle >= settings.timeoutNanos() - settings.warningNanos()) {
            session.warned = true;
            if (idle >= settings.timeoutNanos()) {
                session.lateWarning = true;
                session.lateWarningAt = clock.getAsLong();
            }
            return Action.WARN;
        }
        return idle >= settings.timeoutNanos() && remainingNanos(id, settings) == 0 ? Action.KICK : Action.NONE;
    }
}
