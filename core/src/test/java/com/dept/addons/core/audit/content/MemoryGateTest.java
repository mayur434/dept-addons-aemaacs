package com.dept.addons.core.audit.content;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.common.run.RunBudget;
import java.time.Clock;
import org.junit.jupiter.api.Test;

/** The wait for memory before the stages that hold a whole run. */
class MemoryGateTest {

    private long nanos;
    private long slept;
    private int looks;
    /** The look at the heap from which on it is no longer full. */
    private int freeFrom = Integer.MAX_VALUE;

    private final ServerLoad server = new ServerLoad() {
        @Override
        public double loadPerProcessor() {
            return 50;
        }

        @Override
        public double heapInUse() {
            return ++looks >= freeFrom ? 0.5 : 0.9;
        }
    };

    /** At most 85 percent of the heap, pauses of 5 seconds, patience of 30. */
    private MemoryGate gate() {
        return new MemoryGate(new ContentStages.Environment(AuditRuntime.Pace.of(500, 90, 85, 5, 30), server, resolver -> null, null,
                resource -> null, Clock.systemUTC(), () -> nanos, millis -> {
                    slept += millis;
                    nanos += millis * 1000000L;
                }, 1));
    }

    @Test
    void aStageStartsAtOnceWhenThereIsMemoryHoweverBusyTheProcessorsAre() {
        freeFrom = 1;
        gate().await(() -> false);
        assertEquals(0, slept);
    }

    @Test
    void aStageWaitsUntilMemoryIsFree() {
        freeFrom = 4;
        gate().await(() -> false);
        assertEquals(15000, slept);
    }

    @Test
    void aRunEndsAsTooLargeWhenTheMemoryUseStaysHigh() {
        EndRun end = assertThrows(EndRun.class, () -> gate().await(() -> false));
        assertEquals(Throttle.TOO_LARGE, end.getMessage());
        assertEquals(30000, slept);
    }

    @Test
    void aStopEndsTheWait() {
        RunBudget.Aborted aborted = assertThrows(RunBudget.Aborted.class, () -> gate().await(() -> slept >= 10000));
        assertEquals(RunBudget.Reason.CANCELLED, aborted.reason());
        assertEquals(10000, slept);
    }
}
