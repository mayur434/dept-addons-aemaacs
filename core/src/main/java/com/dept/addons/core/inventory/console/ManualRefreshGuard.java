package com.dept.addons.core.inventory.console;

import java.time.Duration;
import java.time.Instant;

/**
 * The rule that protects the server from repeated manual refreshes: Refresh now is accepted at most once in a configurable time
 * (3 hours unless an environment says otherwise). A refresh reads every component and counts every page that uses it, so it is
 * the heavy action of the add-on. The automatic refresh follows its own schedule and is not part of this rule.
 *
 * <p>Pure logic, kept apart from the servlet so that the edge cases are tested: what an unreadable setting means, what happens at
 * the boundary, and what a clock that was set back does.
 */
public final class ManualRefreshGuard {

    public static final int DEFAULT_MINUTES = 180;

    /** The longest interval that can be configured: a week. */
    public static final int MAX_MINUTES = 7 * 24 * 60;

    private ManualRefreshGuard() {
    }

    /**
     * The configured minimum number of minutes between two manual refreshes. A value that is empty, not a number, still an
     * unresolved placeholder or negative means the default, so a typo can never switch the guard off. Zero means no limit and is
     * for local development only; the servlet says so in the log. Longer than a week is cut to a week.
     */
    public static int parseMinutes(String text) {
        if (text == null || text.trim().isEmpty()) {
            return DEFAULT_MINUTES;
        }
        try {
            long v = Long.parseLong(text.trim());
            return v < 0 ? DEFAULT_MINUTES : (int) Math.min(v, MAX_MINUTES);
        } catch (NumberFormatException e) {
            return DEFAULT_MINUTES;
        }
    }

    /** The answer to "may a manual refresh start now?". */
    public static final class Decision {
        public final boolean allowed;
        /** When the next manual refresh is possible; null when there is no limit or nothing was run before. */
        public final Instant nextAllowedAt;
        public final long retryAfterSeconds;

        Decision(boolean allowed, Instant nextAllowedAt, long retryAfterSeconds) {
            this.allowed = allowed;
            this.nextAllowedAt = nextAllowedAt;
            this.retryAfterSeconds = retryAfterSeconds;
        }
    }

    /**
     * @param lastAcceptedAt when the previous manual refresh was accepted, or null if there was none
     * @param minimum        the interval; zero or less means no limit
     */
    public static Decision decide(Instant now, Instant lastAcceptedAt, Duration minimum) {
        if (minimum == null || minimum.isZero() || minimum.isNegative() || lastAcceptedAt == null) {
            return new Decision(true, null, 0L);
        }
        // a clock that was set back must not keep the button locked for the whole difference: count from now at the latest
        Instant last = lastAcceptedAt.isAfter(now) ? now : lastAcceptedAt;
        Instant next = last.plus(minimum);
        if (!now.isBefore(next)) {
            return new Decision(true, null, 0L);
        }
        long seconds = Duration.between(now, next).getSeconds();
        if (Duration.between(now, next).getNano() > 0) {
            seconds++;
        }
        return new Decision(false, next, seconds);
    }

    /** A wait in words a person reads at a glance: "2 h 52 min", "45 min", "3 h", "less than a minute". */
    public static String describe(Duration d) {
        long seconds = Math.max(0L, d.getSeconds());
        if (seconds < 60) {
            return "less than a minute";
        }
        long minutes = (seconds + 59) / 60;
        long h = minutes / 60;
        long m = minutes % 60;
        if (h == 0) {
            return m + " min";
        }
        return m == 0 ? h + " h" : h + " h " + m + " min";
    }

    /** The interval in words: "3 hours", "90 minutes", "1 hour", "1 minute". */
    public static String interval(int minutes) {
        if (minutes % 60 == 0) {
            int h = minutes / 60;
            return h + (h == 1 ? " hour" : " hours");
        }
        return minutes + (minutes == 1 ? " minute" : " minutes");
    }
}
