package com.dept.addons.core.inventory.scan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class RunBudgetTest {

    private final AtomicLong now = new AtomicLong(1_000_000_000L);
    private final long[] slept = new long[1];
    private final LongSupplier clock = new LongSupplier() {
        @Override
        public long getAsLong() {
            return now.get();
        }
    };
    private final RunBudget.Sleeper sleeper = new RunBudget.Sleeper() {
        @Override
        public void sleep(long millis) {
            slept[0] += millis;
        }
    };

    private RunBudget budget(long maxMillis, long maxNodes, int yieldEvery) {
        return new RunBudget(maxMillis, maxNodes, yieldEvery, 5, clock, sleeper);
    }

    private static RunBudget.Reason reasonOf(final RunBudget b, int calls) {
        try {
            for (int i = 0; i < calls; i++) {
                b.checkpoint();
            }
        } catch (RunBudget.Aborted a) {
            return a.reason();
        }
        return null;
    }

    @Test
    void cancellationStopsTheNextNode() {
        RunBudget b = budget(60_000, 1_000_000, 0);
        b.checkpoint();
        b.cancel();
        assertEquals(RunBudget.Reason.CANCELLED, reasonOf(b, 1));
        assertEquals(1, b.visited());
    }

    @Test
    void theNodeAllowanceIsEnforcedExactly() {
        RunBudget b = budget(60_000, 1000, 0);
        assertEquals(RunBudget.Reason.NODE_LIMIT, reasonOf(b, 5000));
        assertEquals(1001, b.visited());
    }

    @Test
    void theTimeAllowanceIsCheckedWithoutReadingTheClockOnEveryNode() {
        RunBudget b = budget(10, 1_000_000, 0);
        assertEquals(null, reasonOf(b, 1000));
        now.addAndGet(11_000_000L); // 11 ms later
        assertEquals(RunBudget.Reason.TIME_LIMIT, reasonOf(b, RunBudget.CLOCK_CHECK_EVERY));
    }

    @Test
    void theRunPausesEverySoManyNodes() {
        RunBudget b = budget(60_000, 1_000_000, 100);
        reasonOf(b, 1050);
        assertEquals(10, b.yields());
        assertEquals(50, slept[0]);
    }

    @Test
    void yieldingCanBeSwitchedOff() {
        RunBudget b = budget(60_000, 1_000_000, 0);
        reasonOf(b, 5000);
        assertEquals(0, b.yields());
    }

    @Test
    void anInterruptedPauseStopsTheRunAndKeepsTheInterruptFlag() {
        RunBudget b = new RunBudget(60_000, 1000, 1, 5, clock, new RunBudget.Sleeper() {
            @Override
            public void sleep(long millis) throws InterruptedException {
                throw new InterruptedException();
            }
        });
        assertEquals(RunBudget.Reason.CANCELLED, reasonOf(b, 1));
        assertEquals(true, Thread.interrupted());
    }

    @Test
    void abortedCarriesAMessageForTheAdministrator() {
        final RunBudget b = budget(60_000, 1, 0);
        b.checkpoint();
        RunBudget.Aborted a = assertThrows(RunBudget.Aborted.class, new Executable() {
            @Override
            public void execute() {
                b.checkpoint();
            }
        });
        assertEquals("The run reached its limit of 1 nodes", a.getMessage());
    }
}
