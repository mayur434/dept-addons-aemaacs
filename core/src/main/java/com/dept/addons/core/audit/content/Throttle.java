package com.dept.addons.core.audit.content;

import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.common.run.RunBudget;
import java.util.function.LongSupplier;

/**
 * The reading speed of a run. Reads are spread evenly up to the configured number per second. Before each tenth of a second's
 * worth of reading the server is looked at: while its load or memory use is above the limit the run waits, and a run whose
 * waiting does not bring the memory use down ends as too large (scope document, section 15.7).
 */
final class Throttle {

    static final String TOO_LARGE = "Stopped: too large for one run, select fewer projects or narrow the filters.";

    /** What the run does while it waits. */
    interface Listener {
        /** Throws when the run must not go on: it was stopped, or its time is used up. */
        void whileWaiting();

        /** The thread was interrupted while waiting; throws. */
        void interrupted();

        void pauseStarted();

        void paused(long millis);
    }

    private final AuditRuntime.Pace pace;
    private final ServerLoad server;
    private final LongSupplier nanoClock;
    private final RunBudget.Sleeper sleeper;
    private final Listener listener;
    private final int batch;
    private int reads;
    private long batchStarted;

    Throttle(AuditRuntime.Pace pace, ServerLoad server, LongSupplier nanoClock, RunBudget.Sleeper sleeper, Listener listener) {
        this.pace = pace;
        this.server = server;
        this.nanoClock = nanoClock;
        this.sleeper = sleeper;
        this.listener = listener;
        this.batch = Math.max(1, pace.readsPerSecond / 10);
    }

    /** Called once for every read; returns when the read may happen. */
    void read() {
        if (reads == 0) {
            waitForTheServer();
            batchStarted = nanoClock.getAsLong();
        }
        if (++reads >= batch) {
            long early = batchStarted + reads * 1000000000L / pace.readsPerSecond - nanoClock.getAsLong();
            if (early > 0) {
                sleep(Math.max(1L, early / 1000000L));
            }
            reads = 0;
        }
    }

    /** Returns once the server's load and memory use are within the limits. */
    void waitForTheServer() {
        boolean waiting = false;
        Long shortOfMemorySince = null;
        while (true) {
            boolean memory = server.heapInUse() > pace.maxHeap;
            if (!memory && !(server.loadPerProcessor() > pace.maxLoad)) {
                return;
            }
            long now = nanoClock.getAsLong();
            if (!memory) {
                shortOfMemorySince = null;
            } else if (shortOfMemorySince == null) {
                shortOfMemorySince = Long.valueOf(now);
            } else if (now - shortOfMemorySince.longValue() >= pace.heapPatience.toNanos()) {
                throw new EndRun(TOO_LARGE);
            }
            if (!waiting) {
                waiting = true;
                listener.pauseStarted();
            }
            sleep(pace.pause.toMillis());
            listener.paused(pace.pause.toMillis());
            listener.whileWaiting();
        }
    }

    private void sleep(long millis) {
        try {
            sleeper.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            listener.interrupted();
        }
    }
}
