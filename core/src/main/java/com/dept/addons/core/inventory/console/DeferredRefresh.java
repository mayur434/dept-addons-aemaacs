package com.dept.addons.core.inventory.console;

import java.time.Duration;
import java.time.Instant;

/**
 * "Refresh when available": while Refresh now is locked, a person can ask for one refresh to start by itself when the window opens.
 * This class holds the rules; the servlet takes the request and {@link DeferredRefreshJob} acts on it at the due time.
 *
 * <p>Rules: one request waits at a time; it is due a few seconds after the window opens (so the window is certainly open); it does
 * not add load beyond the limit, because it is the one manual refresh the window allows, started for the person; and it is not
 * needed, and is dropped, when a refresh of any kind started after it was requested, because that refresh already has every change
 * the person had made when they asked.
 */
final class DeferredRefresh {

    /** The topic of the one-off scheduled job. Not the refresh topic: saving the settings removes the scheduled jobs of that one. */
    static final String TOPIC = "dept/addons/componentinventory/deferred";

    /** Added to the moment the window opens, so that the window is open when the job runs, whatever the clocks say. */
    static final Duration MARGIN = Duration.ofSeconds(5);

    /** A request that is still waiting this long after it was due is reported as overdue: its job did not run. */
    static final Duration OVERDUE_AFTER = Duration.ofMinutes(10);

    /**
     * Held while a request is taken, cancelled or started, and while a manual refresh is accepted, so that a press at the very moment a
     * waiting refresh comes due cannot give two refreshes in one window.
     */
    static final Object LOCK = new Object();

    /** What the executor does at the due time. */
    enum Action {
        /** Start the refresh. */
        RUN,
        /** Nothing: the request was cancelled or replaced, or another job carries an old request. */
        IGNORE,
        /** Nothing is needed: a refresh started after the request and already has the person's changes. */
        SKIP_REDUNDANT
    }

    private DeferredRefresh() {
    }

    /** When the waiting refresh is due, given the moment the window opens. */
    static Instant dueAt(Instant windowOpensAt) {
        return windowOpensAt.plus(MARGIN);
    }

    /**
     * @param pending           the request in the record, or null when there is none (cancelled)
     * @param jobRequestId      the request the scheduled job was made for
     * @param newestRefreshTime when the newest refresh of any kind (finished, running or waiting in the queue) was started or queued, or null
     */
    static Action decide(ManualRefreshState.Pending pending, String jobRequestId, Instant newestRefreshTime) {
        if (pending == null || jobRequestId == null || !pending.id.equals(jobRequestId)) {
            return Action.IGNORE;
        }
        if (newestRefreshTime != null && newestRefreshTime.isAfter(pending.requestedAt)) {
            return Action.SKIP_REDUNDANT;
        }
        return Action.RUN;
    }

    /** True when the request should have started by now and has not. */
    static boolean overdue(ManualRefreshState.Pending pending, Instant now) {
        return pending != null && now.isAfter(pending.runAt.plus(OVERDUE_AFTER));
    }
}
