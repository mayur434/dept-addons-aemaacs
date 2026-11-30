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
import com.dept.addons.core.audit.ScheduleWindow;
import com.dept.addons.core.audit.AuditPause;
import com.dept.addons.core.common.run.RunBudget;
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
    private boolean alertWorks = true;
    private final List<AuditPause.State> alerts = new ArrayList<AuditPause.State>();
    private ScheduleWindow window = ScheduleWindow.of("Asia/Kolkata", 0, 24);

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
            (resolver, pause) -> {
                if (!alertWorks) {
                    throw new RunNotifier.NotificationException("no workflow", null);
                }
                alerts.add(pause);
                return "alert-" + alerts.size();
            },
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

    private StagePipeline.Rules rules(boolean on, RunCap cap) {
        return new StagePipeline.Rules(on, cap, Duration.ofHours(2), Duration.ofHours(3), window);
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
    void aMissingFolderRefusesTheRunBeforeItIsCounted() throws PersistenceException {
        AuditRequest request = AuditRequest.builder(AuditFocus.COMPONENT_USAGE, "u").project("brand-a")
                .contentRoot("/content/gone").build(AuditLimits.DEFAULTS);
        String id = RunStore.create(resolver(), request, now).getId();
        step(id, AuditStage.PREPARE);
        assertEquals(RunState.REJECTED, run(id).getState());
        assertTrue(run(id).getMessage().contains("/content/gone"));
        assertEquals(2, AuditGate.state(resolver(), TWO_A_DAY, Duration.ofHours(3), now).runsLeft);
    }

    @Test
    void aContentProblemRefusesTheRunBeforeItIsCounted() throws PersistenceException {
        contentProblem = "The selected folders hold too many pages.";
        String id = newRun();
        step(id, AuditStage.PREPARE);
        assertEquals(RunState.REJECTED, run(id).getState());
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
    void aStageThatNoticesTheStopWhileWorkingEndsTheRunAsStopped() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        queued.clear();
        duringWork = () -> {
            try {
                RunStore.requestStop(resolver(), id, "admin1");
            } catch (PersistenceException e) {
                throw new IllegalStateException(e);
            }
            RunBudget budget = RunBudget.standard(60000, 100000);
            budget.cancel();
            budget.checkpoint();
        };
        assertEquals(StagePipeline.Outcome.DONE, step(id, AuditStage.COMPONENTS));
        assertEquals(RunState.STOPPED, run(id).getState());
        assertEquals("Stopped by admin1.", run(id).getMessage());
        assertTrue(queued.isEmpty());
    }

    @Test
    void aStageThatUsesUpItsAllowanceFailsTheRunAtOnce() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        duringWork = () -> {
            RunBudget budget = RunBudget.standard(60000, 0);
            budget.checkpoint();
        };
        step(id, AuditStage.COMPONENTS);
        assertEquals(RunState.FAILED, run(id).getState());
        assertTrue(run(id).getMessage().contains("limit of 0 nodes"), run(id).getMessage());
    }

    @Test
    void aStageCutShortWithoutAStopIsRepeatedNotSkipped() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        queued.clear();
        duringWork = () -> {
            RunBudget budget = RunBudget.standard(60000, 100000);
            budget.cancel();
            budget.checkpoint();
        };
        assertEquals(StagePipeline.Outcome.RETRY, step(id, AuditStage.COMPONENTS));
        assertEquals(RunState.RUNNING, run(id).getState());
        assertEquals(AuditStage.COMPONENTS, run(id).getStage());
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

    /** A run that starts and then cannot continue. */
    private String failingRun() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        AuditGate.release(resolver(), id);
        step(id, AuditStage.COMPONENTS);
        assertEquals(RunState.FAILED, run(id).getState());
        return id;
    }

    private StagePipeline.Outcome step(String id, AuditStage stage, RunCap cap) {
        return pipeline.execute(resolver(), id, stage, rules(true, cap), () -> false, false);
    }

    @Test
    void twoFailuresInARowPauseAllRunsAndTellTheAdministratorsOnce() throws PersistenceException {
        String first = failingRun();
        assertTrue(!AuditPause.read(resolver()).paused);
        String second = failingRun();
        AuditPause.State pause = AuditPause.read(resolver());
        assertTrue(pause.paused);
        assertEquals("alert-1", pause.alert);
        assertEquals(2, alerts.get(0).failures.size());
        assertEquals(first, alerts.get(0).failures.get(0).runId);
        assertEquals(second, alerts.get(0).failures.get(1).runId);
        assertTrue(alerts.get(0).failures.get(1).message.contains("no longer held its place"));
        pipeline.raiseAlertIfDue(resolver());
        step(second, AuditStage.FINALISE);
        assertEquals(1, alerts.size());
    }

    @Test
    void whilePausedNoRunStartsUntilSomeoneResumes() throws PersistenceException {
        failingRun();
        failingRun();
        String refused = newRun();
        step(refused, AuditStage.PREPARE, RunCap.of(10, 24));
        assertEquals(RunState.REJECTED, run(refused).getState());
        assertTrue(run(refused).getMessage().contains("paused"));
        assertTrue(AuditPause.resume(resolver()));
        String next = newRun();
        step(next, AuditStage.PREPARE, RunCap.of(10, 24));
        assertEquals(RunState.RUNNING, run(next).getState());
        assertTrue(!AuditPause.resume(resolver()));
    }

    @Test
    void aSuccessfulRunBetweenTwoFailuresStartsTheCountAgain() throws PersistenceException {
        RunCap many = RunCap.of(10, 24);
        String a = newRun();
        step(a, AuditStage.PREPARE, many);
        AuditGate.release(resolver(), a);
        step(a, AuditStage.COMPONENTS, many);
        String b = newRun();
        step(b, AuditStage.PREPARE, many);
        queued.removeIf(x -> true);
        for (AuditStage stage : run(b).getRequest(AuditLimits.DEFAULTS).plan().subList(1, 6)) {
            step(b, stage, many);
        }
        assertEquals(RunState.SUCCEEDED, run(b).getState());
        String c = newRun();
        step(c, AuditStage.PREPARE, many);
        AuditGate.release(resolver(), c);
        step(c, AuditStage.COMPONENTS, many);
        assertTrue(!AuditPause.read(resolver()).paused);
    }

    @Test
    void refusedAndStoppedRunsAreNotFailures() throws PersistenceException {
        contentProblem = "Too many pages.";
        step(newRun(), AuditStage.PREPARE);
        step(newRun(), AuditStage.PREPARE);
        contentProblem = null;
        String stopped = newRun();
        RunStore.requestStop(resolver(), stopped, "lead");
        step(stopped, AuditStage.PREPARE);
        assertTrue(AuditPause.read(resolver()).failures.isEmpty());
    }

    @Test
    void anAlertThatCannotBeSentIsTriedAgain() throws PersistenceException {
        alertWorks = false;
        failingRun();
        failingRun();
        assertTrue(AuditPause.read(resolver()).paused);
        assertNull(AuditPause.read(resolver()).alert);
        alertWorks = true;
        pipeline.raiseAlertIfDue(resolver());
        assertEquals("alert-1", AuditPause.read(resolver()).alert);
    }

    private String scheduledRun(Instant due) throws PersistenceException {
        return RunStore.create(resolver(), AuditFixtures.usage("author1"), now, due).getId();
    }

    @Test
    void aScheduledRunStartsWhenItIsDueAndNotBefore() throws PersistenceException {
        String id = scheduledRun(now.plus(Duration.ofHours(5)));
        assertEquals(RunState.SCHEDULED, run(id).getState());
        assertEquals(StagePipeline.Outcome.DONE, step(id, AuditStage.PREPARE));
        assertEquals(RunState.SCHEDULED, run(id).getState());
        assertNull(lock());
        now = now.plus(Duration.ofHours(5));
        step(id, AuditStage.PREPARE);
        assertEquals(RunState.RUNNING, run(id).getState());
    }

    @Test
    void aScheduledRunThatCouldOnlyStartOutsideTheAllowedHoursIsRefused() throws PersistenceException {
        window = ScheduleWindow.of("Asia/Kolkata", 0, 9);
        // 10:00 UTC is 15:30 in India
        String id = scheduledRun(now.minus(Duration.ofHours(12)));
        step(id, AuditStage.PREPARE);
        assertEquals(RunState.REJECTED, run(id).getState());
        assertTrue(run(id).getMessage().contains("between 00:00 and 09:00 IST"), run(id).getMessage());
        assertNull(lock());
    }

    @Test
    void aCancelledScheduledRunIsClosedAtOnce() throws PersistenceException {
        String id = scheduledRun(now.plus(Duration.ofDays(3)));
        RunStore.requestStop(resolver(), id, "lead1");
        step(id, AuditStage.PREPARE);
        assertEquals(RunState.STOPPED, run(id).getState());
        assertEquals("Cancelled by lead1.", run(id).getMessage());
    }
}
