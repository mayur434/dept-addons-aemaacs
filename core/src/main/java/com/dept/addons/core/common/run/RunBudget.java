package com.dept.addons.core.common.run;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Keeps one background run polite and bounded. Every node a run touches calls {@link #checkpoint()}, which
 * <ul>
 *   <li>stops the run when it is cancelled (the console's Stop button, a job stop, a shutdown),</li>
 *   <li>stops it when it has used its time or node allowance, so a run can never go on for ever,</li>
 *   <li>and pauses briefly every so many nodes, so editors on the same Author instance keep their repository throughput.</li>
 * </ul>
 * A stopped run throws {@link Aborted}; the caller keeps its last good result and reports the reason.
 */
public final class RunBudget {

    public enum Reason {
        CANCELLED, TIME_LIMIT, NODE_LIMIT
    }

    /** The run was stopped on purpose. Not an error in the code: the reason says why. */
    public static final class Aborted extends RuntimeException {
        private static final long serialVersionUID = 1L;
        private final Reason reason;

        Aborted(Reason reason, String message) {
            super(message, null, false, false);
            this.reason = reason;
        }

        public Reason reason() {
            return reason;
        }
    }

    /** Pauses the calling thread; replaceable so tests do not really sleep. */
    public interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    static final int CLOCK_CHECK_EVERY = 256;

    private final long deadlineNanos;
    private final long maxNodes;
    private final int yieldEvery;
    private final long yieldMillis;
    private final LongSupplier nanoClock;
    private final Sleeper sleeper;
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private volatile BooleanSupplier stopSignal;
    private long visited;
    private long yields;

    public RunBudget(long maxMillis, long maxNodes, int yieldEvery, long yieldMillis, LongSupplier nanoClock, Sleeper sleeper) {
        this.nanoClock = nanoClock;
        this.deadlineNanos = nanoClock.getAsLong() + maxMillis * 1_000_000L;
        this.maxNodes = maxNodes;
        this.yieldEvery = yieldEvery;
        this.yieldMillis = yieldMillis;
        this.sleeper = sleeper;
    }

    /** A budget with the product defaults: yield 5 ms every 2000 nodes, real clock, real sleep. */
    public static RunBudget standard(long maxMillis, long maxNodes) {
        return new RunBudget(maxMillis, maxNodes, 2000, 5, new LongSupplier() {
            @Override
            public long getAsLong() {
                return System.nanoTime();
            }
        }, new Sleeper() {
            @Override
            public void sleep(long millis) throws InterruptedException {
                Thread.sleep(millis);
            }
        });
    }

    /**
     * Also stops the run when the supplier says so (for a Sling job: {@code ctx::isStopped}). It is asked every
     * {@value #CLOCK_CHECK_EVERY} nodes, not on every node.
     */
    public RunBudget stopWhen(BooleanSupplier signal) {
        this.stopSignal = signal;
        return this;
    }

    /** Safe to call from another thread. */
    public void cancel() {
        cancelled.set(true);
    }

    public boolean isCancelled() {
        return cancelled.get();
    }

    public long visited() {
        return visited;
    }

    public long yields() {
        return yields;
    }

    /** Called once per node by the single thread that runs the scan. */
    public void checkpoint() {
        if (cancelled.get()) {
            throw new Aborted(Reason.CANCELLED, "The run was stopped");
        }
        visited++;
        if (visited > maxNodes) {
            throw new Aborted(Reason.NODE_LIMIT, "The run reached its limit of " + maxNodes + " nodes");
        }
        if (visited % CLOCK_CHECK_EVERY == 0) {
            BooleanSupplier signal = stopSignal;
            if (signal != null && signal.getAsBoolean()) {
                throw new Aborted(Reason.CANCELLED, "The run was stopped");
            }
            if (nanoClock.getAsLong() - deadlineNanos > 0) {
                throw new Aborted(Reason.TIME_LIMIT, "The run reached its time limit");
            }
        }
        if (yieldEvery > 0 && visited % yieldEvery == 0) {
            yields++;
            try {
                sleeper.sleep(yieldMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new Aborted(Reason.CANCELLED, "The run was interrupted");
            }
        }
    }
}
