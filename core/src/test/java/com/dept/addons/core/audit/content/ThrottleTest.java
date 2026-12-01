package com.dept.addons.core.audit.content;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditRuntime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ThrottleTest {

    private long nanos;
    private double load = 0.2;
    private double heap = 0.2;
    private int looks;
    private int busyLooks;
    private int pauses;
    private long paused;
    private final List<Long> slept = new ArrayList<Long>();

    private final ServerLoad server = new ServerLoad() {
        @Override
        public double loadPerProcessor() {
            return ++looks <= busyLooks ? 9 : load;
        }

        @Override
        public double heapInUse() {
            return heap;
        }
    };

    private Throttle throttle(int readsPerSecond) {
        return new Throttle(AuditRuntime.Pace.of(readsPerSecond, 90, 85, 5, 60), server, () -> nanos, millis -> {
            slept.add(Long.valueOf(millis));
            nanos += millis * 1000000L;
        }, new Throttle.Listener() {
            @Override
            public void whileWaiting() {
                if (nanos > 3600L * 1000000000L) {
                    throw new EndRun("time is up");
                }
            }

            @Override
            public void interrupted() {
                throw new AssertionError();
            }

            @Override
            public void pauseStarted() {
                pauses++;
            }

            @Override
            public void paused(long millis) {
                paused += millis;
            }
        });
    }

    @Test
    void readsAreSpreadUpToTheLimitPerSecond() {
        Throttle throttle = throttle(100);
        for (int i = 0; i < 1000; i++) {
            throttle.read();
        }
        assertEquals(10000L, nanos / 1000000L, "1000 reads at 100 a second take ten seconds");
        assertEquals(100, slept.size());
        assertEquals(0, pauses);
    }

    @Test
    void slowReadsAreNotSlowedFurther() {
        Throttle throttle = throttle(100);
        for (int i = 0; i < 100; i++) {
            nanos += 50000000L;
            throttle.read();
        }
        assertTrue(slept.isEmpty(), slept.toString());
    }

    @Test
    void aBusyServerIsWaitedFor() {
        busyLooks = 3;
        throttle(100).read();
        assertEquals(1, pauses);
        assertEquals(15000L, paused);
    }

    @Test
    void memoryThatStaysHighEndsTheRunAsTooLarge() {
        heap = 0.9;
        EndRun end = assertThrows(EndRun.class, () -> throttle(100).read());
        assertEquals("Stopped: too large for one run, select fewer projects or narrow the filters.", end.getMessage());
        assertEquals(60000L, paused, "only after the patience is used up");
    }

    @Test
    void aLoadThatStaysHighLeavesTheDecisionToTheTimeLimit() {
        load = 9;
        assertEquals("time is up", assertThrows(EndRun.class, () -> throttle(100).read()).getMessage());
    }

    @Test
    void unknownLoadAndMemoryNeverPause() {
        load = -1;
        heap = -1;
        throttle(100).read();
        assertEquals(0, pauses);
    }

    @Test
    void theJavaMachineAnswersAboutItself() {
        double used = ServerLoad.JVM.heapInUse();
        assertTrue(used > 0 && used <= 1, String.valueOf(used));
        ServerLoad.JVM.loadPerProcessor();
    }
}
