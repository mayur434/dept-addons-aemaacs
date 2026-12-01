package com.dept.addons.core.audit.content;

import com.dept.addons.core.common.run.RunBudget;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The wait before a stage that holds a whole run in memory (analyse, derive, report): while more long-lived heap is in use
 * than the content stages accept, it waits as they do, and ends the run as too large if the memory use stays there.
 */
public final class MemoryGate {

    private static final Logger LOG = LoggerFactory.getLogger(MemoryGate.class);

    private final ContentStages.Environment environment;

    public MemoryGate(ContentStages.Environment environment) {
        this.environment = environment;
    }

    /**
     * @throws EndRun            if the memory use did not come down in time
     * @throws RunBudget.Aborted if the run was stopped or the thread interrupted while waiting
     */
    public void await(final BooleanSupplier stop) {
        final ServerLoad server = environment.server;
        ServerLoad memoryOnly = new ServerLoad() {
            @Override
            public double loadPerProcessor() {
                return -1;
            }

            @Override
            public double heapInUse() {
                return server.heapInUse();
            }
        };
        // only cancelled and then asked, to end the wait the way a stopped content stage ends
        final RunBudget budget = new RunBudget(0, 0, 0, 0, environment.nanoClock, environment.sleeper);
        new Throttle(environment.pace, memoryOnly, environment.nanoClock, environment.sleeper, new Throttle.Listener() {
            @Override
            public void whileWaiting() {
                if (stop.getAsBoolean()) {
                    interrupted();
                }
            }

            @Override
            public void interrupted() {
                budget.cancel();
                budget.checkpoint();
            }

            @Override
            public void pauseStarted() {
                LOG.info("An audit run waits for memory before it goes on");
            }

            @Override
            public void paused(long millis) {
                // the read volume counts only the pauses of reading
            }
        }).waitForTheServer();
    }
}
