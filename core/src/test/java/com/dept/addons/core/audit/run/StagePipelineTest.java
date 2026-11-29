package com.dept.addons.core.audit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.RunCap;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class StagePipelineTest {

    private static final RunCap TWO_A_DAY = RunCap.of(2, 24);

    private final AemContext context = new AemContext();
    private final LinkedList<AuditStage> queued = new LinkedList<AuditStage>();
    private final List<AuditStage> worked = new ArrayList<AuditStage>();
    private final List<RunState> told = new ArrayList<RunState>();
    private Instant now = Instant.parse("2026-12-01T10:00:00Z");
    private boolean queueWorks = true;
    private boolean notifierWorks = true;
    private RuntimeException workFailure;
    private Runnable duringWork;
    private String contentProblem;

    private final StagePipeline pipeline = new StagePipeline(
            (stage, runId) -> queueWorks && queued.add(stage),
            (resolver, run) -> {
                if (!notifierWorks) {
                    throw new RunNotifier.NotificationException("no inbox", null);
                }
                told.add(run.getState());
                return Collections.singletonList("task-" + told.size());
            },
            (resolver, runId, stage, request, stop) -> {
                worked.add(stage);
                if (duringWork != null) {
                    duringWork.run();
                }
                if (workFailure != null) {
                    throw workFailure;
                }
            },
            (resolver, request) -> contentProblem,
            new Clock() {
                @Override
                public ZoneId getZone() {
                    return ZoneOffset.UTC;
                }

                @Override
                public Clock withZone(ZoneId zone) {
                    return this;
                }

                @Override
                public Instant instant() {
                    return now;
                }
            });

    @BeforeEach
    void repository() {
        AuditFixtures.repository(context);
    }

    private ResourceResolver resolver() {
        return context.resourceResolver();
    }

    private static StagePipeline.Rules rules(boolean on, RunCap cap) {
        return new StagePipeline.Rules(on, cap, Duration.ofHours(2), Duration.ofHours(3));
    }

    private String newRun() throws PersistenceException {
        return RunStore.create(resolver(), AuditFixtures.usage("author1"), now).getId();
    }

    private StagePipeline.Outcome step(String id, AuditStage stage) {
        return pipeline.execute(resolver(), id, stage, rules(true, TWO_A_DAY), () -> false, false);
    }

    private AuditRun run(String id) {
        return RunStore.find(resolver(), id);
    }

    private String lock() {
        return AuditGate.holder(resolver());
    }

    private void drain(String id) {
        step(id, AuditStage.PREPARE);
        while (!queued.isEmpty()) {
            step(id, queued.removeFirst());
        }
    }

    @Test
    void anEmptyRunGoesThroughItsStagesAndSucceeds() throws PersistenceException {
        String id = newRun();
        drain(id);
        assertEquals(RunState.SUCCEEDED, run(id).getState());
        assertEquals(java.util.Arrays.asList(AuditStage.COMPONENTS, AuditStage.USAGE, AuditStage.ANALYSE, AuditStage.REPORT), worked);
        assertEquals(6, run(id).getStageLog().size());
        assertNull(run(id).getStage());
        assertNull(lock());
        assertEquals(Collections.singletonList(RunState.SUCCEEDED), told);
        assertEquals(Collections.singletonList("task-1"), run(id).getNotificationIds());
    }

    @Test
    void theRunHoldsTheLockBetweenStages() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        assertEquals(RunState.RUNNING, run(id).getState());
        assertEquals(id, lock());
        assertEquals(AuditStage.COMPONENTS, run(id).getStage());
    }

    @Test
    void aRepeatedJobOfAFinishedStageQueuesTheNextOneAgainButDoesNotRepeatTheWork() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        step(id, AuditStage.COMPONENTS);
        queued.clear();
        assertEquals(StagePipeline.Outcome.DONE, step(id, AuditStage.COMPONENTS));
        assertEquals(Collections.singletonList(AuditStage.USAGE), queued);
        assertEquals(1, worked.size());
    }

    @Test
    void anOlderJobIsIgnored() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        step(id, AuditStage.COMPONENTS);
        step(id, AuditStage.USAGE);
        queued.clear();
        step(id, AuditStage.COMPONENTS);
        assertTrue(queued.isEmpty());
        assertEquals(2, worked.size());
    }

    @Test
    void aSecondRunIsRefusedWhileTheFirstRuns() throws PersistenceException {
        String first = newRun();
        step(first, AuditStage.PREPARE);
        String second = newRun();
        step(second, AuditStage.PREPARE);
        assertEquals(RunState.REJECTED, run(second).getState());
        assertTrue(run(second).getMessage().contains("another audit is running"));
        assertEquals(first, lock());
    }

    @Test
    void theRunLimitRefusesAndSaysWhenTheNextRunMayStart() throws PersistenceException {
        drain(newRun());
        drain(newRun());
        Instant firstStart = now;
        String third = newRun();
        step(third, AuditStage.PREPARE);
        assertEquals(RunState.REJECTED, run(third).getState());
        assertEquals(firstStart.plus(Duration.ofHours(24)), run(third).getNextAllowedAt());
        assertTrue(run(third).getMessage().contains("2 runs in 24 hours"), run(third).getMessage());
        assertEquals(RunState.REJECTED, told.get(2));
    }

    @Test
    void aMissingFolderFailsBeforeTheRunIsCounted() throws PersistenceException {
        AuditRequest request = AuditRequest.builder(AuditFocus.COMPONENT_USAGE, "u").project("brand-a")
                .contentRoot("/content/gone").build(AuditLimits.DEFAULTS);
        String id = RunStore.create(resolver(), request, now).getId();
        step(id, AuditStage.PREPARE);
        assertEquals(RunState.FAILED, run(id).getState());
        assertTrue(run(id).getMessage().contains("/content/gone"));
        assertEquals(2, AuditGate.state(resolver(), TWO_A_DAY, Duration.ofHours(3), now).runsLeft);
    }

    @Test
    void aContentProblemFailsBeforeTheRunIsCounted() throws PersistenceException {
        contentProblem = "The selected folders hold too many pages.";
        String id = newRun();
        step(id, AuditStage.PREPARE);
        assertEquals(RunState.FAILED, run(id).getState());
        assertEquals("Not started: The selected folders hold too many pages.", run(id).getMessage());
        assertEquals(2, AuditGate.state(resolver(), TWO_A_DAY, Duration.ofHours(3), now).runsLeft);
        assertNull(lock());
    }

    @Test
    void switchingOffStopsTheRunAndFreesTheLock() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        pipeline.execute(resolver(), id, AuditStage.COMPONENTS, rules(false, TWO_A_DAY), () -> false, false);
        assertEquals(RunState.STOPPED, run(id).getState());
        assertTrue(run(id).getMessage().contains("switched off"));
        assertTrue(worked.isEmpty());
        assertNull(lock());
    }

    @Test
    void aStopRequestEndsTheRunAtItsNextStep() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        assertTrue(RunStore.requestStop(resolver(), id, "lead1"));
        step(id, AuditStage.COMPONENTS);
        assertEquals(RunState.STOPPED, run(id).getState());
        assertEquals("Stopped by lead1.", run(id).getMessage());
        assertNull(lock());
    }

    @Test
    void aStopRequestedWhileAStageWorksEndsTheRunAfterIt() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        queued.clear();
        duringWork = () -> {
            try {
                RunStore.requestStop(resolver(), id, "lead1");
            } catch (PersistenceException e) {
                throw new IllegalStateException(e);
            }
        };
        step(id, AuditStage.COMPONENTS);
        assertEquals(RunState.STOPPED, run(id).getState());
        assertTrue(queued.isEmpty());
    }

    @Test
    void aStoppedJobStopsTheRun() throws PersistenceException {
        String id = newRun();
        pipeline.execute(resolver(), id, AuditStage.PREPARE, rules(true, TWO_A_DAY), () -> true, false);
        assertEquals(RunState.STOPPED, run(id).getState());
        assertEquals(2, AuditGate.state(resolver(), TWO_A_DAY, Duration.ofHours(3), now).runsLeft);
    }

    @Test
    void aStageWithoutTheLockDoesNotWork() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        AuditGate.release(resolver(), id);
        step(id, AuditStage.COMPONENTS);
        assertEquals(RunState.FAILED, run(id).getState());
        assertTrue(worked.isEmpty());
    }

    @Test
    void aRunThatTakesTooLongFails() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        now = now.plus(Duration.ofHours(2)).plusSeconds(1);
        step(id, AuditStage.COMPONENTS);
        assertEquals(RunState.FAILED, run(id).getState());
        assertTrue(run(id).getMessage().contains("120 minutes"));
    }

    @Test
    void aFailingStageIsRetriedAndThenFailsTheRunWithAReference() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        workFailure = new IllegalStateException("boom");
        assertEquals(StagePipeline.Outcome.RETRY, step(id, AuditStage.COMPONENTS));
        assertEquals(RunState.RUNNING, run(id).getState());
        assertEquals(StagePipeline.Outcome.DROP,
                pipeline.execute(resolver(), id, AuditStage.COMPONENTS, rules(true, TWO_A_DAY), () -> false, true));
        assertEquals(RunState.FAILED, run(id).getState());
        assertTrue(run(id).getMessage().contains("Reference: " + id));
        assertTrue(!run(id).getMessage().contains("boom"), "no technical detail for people");
        assertNull(lock());
    }

    @Test
    void aStageThatCannotBeQueuedIsRetriedThenFails() throws PersistenceException {
        String id = newRun();
        queueWorks = false;
        assertEquals(StagePipeline.Outcome.RETRY, step(id, AuditStage.PREPARE));
        assertEquals(RunState.RUNNING, run(id).getState());
        queueWorks = true;
        assertEquals(StagePipeline.Outcome.DONE, step(id, AuditStage.PREPARE));
        assertEquals(Collections.singletonList(AuditStage.COMPONENTS), queued);
        queueWorks = false;
        pipeline.execute(resolver(), id, AuditStage.COMPONENTS, rules(true, TWO_A_DAY), () -> false, true);
        assertEquals(RunState.FAILED, run(id).getState());
        assertNull(lock());
    }

    @Test
    void aFailedNotificationNeverChangesTheOutcomeAndIsTriedAgain() throws PersistenceException {
        notifierWorks = false;
        String id = newRun();
        drain(id);
        assertEquals(RunState.SUCCEEDED, run(id).getState());
        assertEquals("no inbox", run(id).getNotificationProblem());
        notifierWorks = true;
        step(id, AuditStage.FINALISE);
        step(id, AuditStage.FINALISE);
        assertEquals(1, told.size());
        assertNotNull(run(id).getNotificationIds());
        assertNull(run(id).getNotificationProblem());
    }

    @Test
    void aJobForARunThatIsGoneIsDropped() {
        assertEquals(StagePipeline.Outcome.DROP, step("20261201-100000-00000000", AuditStage.PREPARE));
    }
}
