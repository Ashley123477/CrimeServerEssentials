package uk.co.crimecraft.crimeserveressentials.permission;

import java.util.ArrayList;
import java.util.List;

/** A command claim is reserved while queued, then committed only after execution begins.
 * Once an executable is entered, keep the claim even on error: arbitrary mod commands can
 * change the world before reporting failure, and automatically retrying would duplicate it.
 */
public final class QuestRewardClaims {
    private static final ThreadLocal<Claim> CURRENT = new ThreadLocal<>();
    private QuestRewardClaims() {}

    static final class Claim {
        final Runnable commit, failure, partialFailure, release;
        final List<Runnable> notifications = new ArrayList<>();
        int pending;
        boolean ended, entered, failed, finished;
        Claim(Runnable commit, Runnable failure, Runnable partialFailure, Runnable release) {
            this.commit = commit; this.failure = failure; this.partialFailure = partialFailure; this.release = release;
        }
        void finish() {
            if (!ended || pending != 0 || finished) return;
            finished = true;
            try {
                if (entered) {
                    commit.run();
                    if (failed) partialFailure.run(); else notifications.forEach(Runnable::run);
                }
                else failure.run();
            } finally { release.run(); }
        }
    }

    public static void claim(Runnable action, Runnable commit, Runnable failure, Runnable release) {
        claim(action, commit, failure, () -> {}, release);
    }

    public static void claim(Runnable action, Runnable commit, Runnable failure, Runnable partialFailure, Runnable release) {
        var previous = CURRENT.get();
        var claim = new Claim(commit, failure, partialFailure, release);
        CURRENT.set(claim);
        try { action.run(); }
        catch (RuntimeException | Error problem) { claim.failed = true; throw problem; }
        finally {
            if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
            claim.ended = true;
            claim.finish();
        }
    }

    static Claim queued() {
        var claim = CURRENT.get();
        if (claim != null) claim.pending++;
        return claim;
    }
    static void closed(Claim claim) {
        if (claim != null) { claim.pending--; claim.finish(); }
    }

    public static void notifyClaim(Runnable notification) {
        var claim = CURRENT.get();
        if (claim == null) notification.run(); else claim.notifications.add(notification);
    }
}
