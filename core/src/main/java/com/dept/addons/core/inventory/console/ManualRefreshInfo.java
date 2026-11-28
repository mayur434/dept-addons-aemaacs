package com.dept.addons.core.inventory.console;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * What a person needs to know about Refresh now, in one place: when the library was last refreshed (by anyone, by hand or by the
 * schedule), whether Refresh now may be used, when it may be used again and when the next automatic refresh is. The console shows
 * it before the button is pressed, and the same words come back when a press is refused, so the answer to "why not now" is always
 * "the library is current up to then; what you change now appears at X".
 */
final class ManualRefreshInfo {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH);

    final int minMinutes;
    final Instant now;
    final ManualRefreshGuard.Decision decision;
    final Instant lastManualAt;
    final String lastManualBy;
    /** The last run that produced a library, whoever started it; null when there is none in the history. */
    final Instant lastRefreshAt;
    final String lastRefreshTrigger;
    final String lastRefreshBy;
    /** The next automatic refresh, or null when the schedule is off. */
    final Instant nextScheduledAt;
    /** A refresh that waits for the window to open, or null. */
    final ManualRefreshState.Pending pending;
    /** What happened to the last waiting refresh, or null. */
    final ManualRefreshState.Outcome outcome;

    ManualRefreshInfo(int minMinutes, Instant now, ManualRefreshGuard.Decision decision, Instant lastManualAt, String lastManualBy,
            Instant lastRefreshAt, String lastRefreshTrigger, String lastRefreshBy, Instant nextScheduledAt) {
        this(minMinutes, now, decision, lastManualAt, lastManualBy, lastRefreshAt, lastRefreshTrigger, lastRefreshBy, nextScheduledAt, null, null);
    }

    ManualRefreshInfo(int minMinutes, Instant now, ManualRefreshGuard.Decision decision, Instant lastManualAt, String lastManualBy,
            Instant lastRefreshAt, String lastRefreshTrigger, String lastRefreshBy, Instant nextScheduledAt, ManualRefreshState.Pending pending,
            ManualRefreshState.Outcome outcome) {
        this.minMinutes = minMinutes;
        this.now = now;
        this.decision = decision;
        this.lastManualAt = lastManualAt;
        this.lastManualBy = lastManualBy;
        this.lastRefreshAt = lastRefreshAt;
        this.lastRefreshTrigger = lastRefreshTrigger;
        this.lastRefreshBy = lastRefreshBy;
        this.nextScheduledAt = nextScheduledAt;
        this.pending = pending;
        this.outcome = outcome;
    }

    Map<String, Object> toJson(ZoneId zone) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("minIntervalMinutes", Integer.valueOf(minMinutes));
        m.put("limited", Boolean.valueOf(minMinutes > 0));
        m.put("allowedNow", Boolean.valueOf(decision.allowed));
        m.put("nextAllowedAt", decision.nextAllowedAt == null ? null : decision.nextAllowedAt.toString());
        m.put("retryAfterSeconds", Long.valueOf(decision.retryAfterSeconds));
        if (lastManualAt != null) {
            Map<String, Object> last = new LinkedHashMap<String, Object>();
            last.put("at", lastManualAt.toString());
            last.put("by", lastManualBy == null ? "" : lastManualBy);
            m.put("lastManual", last);
        }
        if (lastRefreshAt != null) {
            Map<String, Object> last = new LinkedHashMap<String, Object>();
            last.put("at", lastRefreshAt.toString());
            last.put("trigger", lastRefreshTrigger == null ? "" : lastRefreshTrigger);
            last.put("by", lastRefreshBy == null ? "" : lastRefreshBy);
            m.put("lastRefresh", last);
        }
        m.put("nextScheduledAt", nextScheduledAt == null ? null : nextScheduledAt.toString());
        if (pending != null) {
            Map<String, Object> d = new LinkedHashMap<String, Object>();
            d.put("pending", Boolean.TRUE);
            d.put("by", pending.by);
            d.put("requestedAt", pending.requestedAt.toString());
            d.put("runAt", pending.runAt.toString());
            d.put("overdue", Boolean.valueOf(DeferredRefresh.overdue(pending, now)));
            m.put("deferred", d);
        }
        if (outcome != null) {
            Map<String, Object> o = new LinkedHashMap<String, Object>();
            o.put("kind", outcome.kind);
            o.put("at", outcome.at.toString());
            if (outcome.refreshAt != null) {
                o.put("refreshAt", outcome.refreshAt.toString());
            }
            if (outcome.refreshTrigger != null) {
                o.put("refreshTrigger", outcome.refreshTrigger);
            }
            if (outcome.reason != null) {
                o.put("reason", outcome.reason);
            }
            m.put("lastDeferred", o);
        }
        m.put("serverZone", zone.getId());
        m.put("message", message(zone));
        return m;
    }

    /**
     * The explanation, in the server's time zone (the console writes its own, with the person's local times, from the same facts).
     * When Refresh now may be used it says only that; when it may not, it says what is already in the library and when what is
     * changed from now on will appear.
     */
    String message(ZoneId zone) {
        String interval = ManualRefreshGuard.interval(minMinutes);
        if (decision.allowed) {
            return minMinutes == 0 ? "Refresh now is available."
                    : "Refresh now is available. It can be used once every " + interval + ", to protect the performance of this server.";
        }
        StringBuilder s = new StringBuilder();
        if (lastRefreshAt != null) {
            s.append("The library was refreshed recently (").append(who()).append(" at ").append(at(lastRefreshAt, zone))
                    .append("), so it already has every change made before then. ");
        }
        s.append("Refresh now can be used once every ").append(interval).append(", to protect the performance of this server. ");
        if (pending != null) {
            // the few seconds of margin after the window opens are an internal detail: say "when it opens"
            Instant opens = pending.runAt.minus(DeferredRefresh.MARGIN);
            s.append("A refresh asked for by ").append(pending.by.isEmpty() ? "someone" : pending.by).append(" is already waiting and will start by itself at ")
                    .append(at(opens, zone)).append(" (in ").append(in(opens)).append("), unless a refresh runs before then. ");
        }
        Instant allowed = decision.nextAllowedAt;
        if (nextScheduledAt != null && nextScheduledAt.isBefore(allowed)) {
            s.append("Changes you make now will appear in the next automatic refresh at ").append(at(nextScheduledAt, zone)).append(" (in ")
                    .append(in(nextScheduledAt)).append("). Refresh now is available again at ").append(at(allowed, zone)).append(" (in ")
                    .append(in(allowed)).append(").");
        } else if (nextScheduledAt != null) {
            s.append("Changes you make now will appear when Refresh now is available again at ").append(at(allowed, zone)).append(" (in ")
                    .append(in(allowed)).append("), or in the automatic refresh at ").append(at(nextScheduledAt, zone)).append(" if you do not use it.");
        } else {
            s.append("Changes you make now will appear when Refresh now is available again at ").append(at(allowed, zone)).append(" (in ")
                    .append(in(allowed)).append("). The automatic refresh is off, so nothing refreshes by itself before then.");
        }
        s.append(" Times are in the server's time zone (").append(zone.getId()).append(").");
        return s.toString();
    }

    private String who() {
        if ("schedule".equals(lastRefreshTrigger)) {
            return "automatically";
        }
        if ("deferred".equals(lastRefreshTrigger)) {
            return lastRefreshBy == null || lastRefreshBy.isEmpty() ? "as asked, when it was due" : "for " + lastRefreshBy + ", as asked, when it was due";
        }
        return lastRefreshBy == null || lastRefreshBy.isEmpty() ? "by hand" : "by " + lastRefreshBy;
    }

    private static String at(Instant t, ZoneId zone) {
        return WHEN.format(t.atZone(zone));
    }

    private String in(Instant t) {
        return ManualRefreshGuard.describe(Duration.between(now, t));
    }
}
