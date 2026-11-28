package uk.co.crimecraft.crimeserveressentials.module.afk;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static uk.co.crimecraft.crimeserveressentials.module.afk.AfkTracker.Action.*;

class AfkTrackerTest {
    private final AtomicLong now = new AtomicLong(100);
    private final AfkTracker tracker = new AfkTracker(now::get);
    private final UUID id = UUID.randomUUID();
    private final AfkSettings settings = new AfkSettings(true, 1, 10, "warning", "kick");
    private void advance(long seconds) { now.addAndGet(TimeUnit.SECONDS.toNanos(seconds)); }
    @Test void warnsOnceThenKicksAtDeadline() {
        tracker.login(id);
        advance(49); assertEquals(NONE, tracker.evaluate(id, settings, false));
        advance(1); assertEquals(WARN, tracker.evaluate(id, settings, false));
        assertEquals(NONE, tracker.evaluate(id, settings, false));
        advance(9); assertEquals(NONE, tracker.evaluate(id, settings, false));
        advance(1); assertEquals(KICK, tracker.evaluate(id, settings, false));
    }
    @Test void exemptionChangesWithoutReconnectAndLateRevocationGetsWarningGrace() {
        tracker.login(id); advance(120);
        assertEquals(NONE, tracker.evaluate(id, settings, true));
        assertEquals(WARN, tracker.evaluate(id, settings, false));
        assertEquals(TimeUnit.SECONDS.toNanos(120), tracker.idleNanos(id));
        advance(9); assertEquals(NONE, tracker.evaluate(id, settings, false));
        advance(1); assertEquals(KICK, tracker.evaluate(id, settings, false));
        assertEquals(NONE, tracker.evaluate(id, settings, true));
    }
    @Test void activityRearmsWarningAndResetsDeadline() {
        tracker.login(id); advance(50); assertEquals(WARN, tracker.evaluate(id, settings, false));
        tracker.activity(id); advance(10); assertEquals(NONE, tracker.evaluate(id, settings, false));
        advance(40); assertEquals(WARN, tracker.evaluate(id, settings, false));
    }
    @Test void reconnectReloadAndUnknownSessionReceiveFullTimeout() {
        tracker.login(id); advance(100); tracker.logout(id); tracker.activity(id);
        assertEquals(NONE, tracker.evaluate(id, settings, false));
        advance(45); tracker.resetAll(); advance(49);
        assertEquals(NONE, tracker.evaluate(id, settings, false));
        tracker.logout(id); tracker.login(id);
        assertEquals(0, tracker.idleNanos(id));
        tracker.clear(); assertEquals(NONE, tracker.evaluate(id, settings, false));
    }
    @Test void enablingAndReloadingShorterTimeoutStartsFresh() {
        tracker.login(id); advance(3600);
        assertEquals(NONE, tracker.evaluate(id, new AfkSettings(false, 1, 0, "", ""), false));
        tracker.resetAll(); assertEquals(NONE, tracker.evaluate(id, settings, false));
    }
    @Test void zeroWarningKicksAtDeadlineAndNanoTimeWrapIsSafe() {
        now.set(Long.MAX_VALUE - TimeUnit.SECONDS.toNanos(30)); tracker.login(id);
        advance(60);
        assertEquals(KICK, tracker.evaluate(id, new AfkSettings(true, 1, 0, "", ""), false));
    }
    @Test void oversizedWarningClampsAndLongPauseDoesNotSkipWarning() {
        tracker.login(id); advance(180);
        var wide = new AfkSettings(true, 1, 600, "", "");
        assertEquals(WARN, tracker.evaluate(id, wide, false));
        advance(58); assertEquals(NONE, tracker.evaluate(id, wide, false));
        advance(1); assertEquals(KICK, tracker.evaluate(id, wide, false));
    }
}
