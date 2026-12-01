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
import com.dept.addons.core.audit.settings.AuditSettings;
import com.dept.addons.core.audit.settings.AuditSettingsStore;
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

    private AuditSettings frozen(String id) throws Exception {
        return FrozenSettings.read(resolver(), id);
    }

    private void saved(int keepRuns, int keepDays) throws PersistenceException {
        org.apache.sling.api.resource.Resource node = resolver().getResource(AuditSettingsStore.PATH);
        if (node == null) {
            context.create().resource(AuditSettingsStore.PATH, "keepRuns", (long) keepRuns, "keepDays", (long) keepDays);
        } else {
            org.apache.sling.api.resource.ModifiableValueMap values = node.adaptTo(org.apache.sling.api.resource.ModifiableValueMap.class);
            values.put("keepRuns", (long) keepRuns);
            values.put("keepDays", (long) keepDays);
        }
        resolver().commit();
    }

    @Test
    void aRunFreezesTheSettingsWhenItStartsAndKeepsThem() throws Exception {
        saved(4, 40);
        String id = newRun();
        assertNull(frozen(id));
        step(id, AuditStage.PREPARE);
        assertEquals(40, frozen(id).keepDays);
        assertEquals(4, frozen(id).keepRuns);
        saved(5, 50);
        drain(id);
        assertEquals(RunState.SUCCEEDED, run(id).getState());
        assertEquals(40, frozen(id).keepDays);
    }

    @Test
    void aRepeatedPrepareKeepsTheFirstCopyOfTheSettings() throws Exception {
        saved(4, 40);
        queueWorks = false;
        String id = newRun();
        step(id, AuditStage.PREPARE);
        saved(5, 50);
        queueWorks = true;
        step(id, AuditStage.PREPARE);
        assertEquals(40, frozen(id).keepDays);
    }

    @Test
    void aRefusedRunHasNoSettings() throws Exception {
        contentProblem = "Too many pages.";
        String id = newRun();
        step(id, AuditStage.PREPARE);
        assertNull(frozen(id));
    }

    /** A pipeline whose notifier records what follows a successful run. */
    private StagePipeline following(List<String> followed, boolean fails) {
        return new StagePipeline((stage, runId) -> queued.add(stage), new RunNotifier() {
            @Override
            public List<String> runFinished(ResourceResolver r, AuditRun finished) throws NotificationException {
                if (!notifierWorks) {
                    throw new NotificationException("no inbox", null);
                }
                return Collections.singletonList("task");
            }

            @Override
            public void runSucceeded(ResourceResolver r, AuditRun succeeded) {
                followed.add(succeeded.getId() + " " + succeeded.getState());
                if (fails) {
                    throw new IllegalStateException("no workflow");
                }
                try {
                    RunStore.recordEmail(r, succeeded.getId(), EmailState.REQUESTED, "Waiting.", 0, now);
                } catch (PersistenceException e) {
                    throw new IllegalStateException(e);
                }
            }
        }, (r, runId, stage, request, stop) -> {
        }, (r, request) -> null, null, Clock.fixed(now, ZoneOffset.UTC));
    }

    private void drain(StagePipeline other, String id) {
        other.execute(resolver(), id, AuditStage.PREPARE, rules(true, TWO_A_DAY), () -> false, false);
        while (!queued.isEmpty()) {
            other.execute(resolver(), id, queued.removeFirst(), rules(true, TWO_A_DAY), () -> false, false);
        }
    }

    @Test
    void whatFollowsASuccessfulRunStartsOnceAndOnlyForSuccess() throws PersistenceException {
        List<String> followed = new ArrayList<String>();
        StagePipeline other = following(followed, false);
        String id = newRun();
        drain(other, id);
        other.execute(resolver(), id, AuditStage.FINALISE, rules(true, TWO_A_DAY), () -> false, false);
        assertEquals(Collections.singletonList(id + " SUCCEEDED"), followed);
        String stopped = newRun();
        RunStore.requestStop(resolver(), stopped, "lead");
        drain(other, stopped);
        assertEquals(1, followed.size());
    }

    @Test
    void whatFollowsASuccessfulRunNeverChangesItsOutcomeEvenWithoutAnInbox() throws PersistenceException {
        notifierWorks = false;
        List<String> followed = new ArrayList<String>();
        String id = newRun();
        drain(following(followed, true), id);
        assertEquals(RunState.SUCCEEDED, run(id).getState());
        assertEquals(1, followed.size());
        assertNull(lock());
    }

    private String scheduledRun(Instant due) throws PersistenceException {
        return RunStore.create(resolver(), AuditFixtures.usage("author1"), now, due).getId();
    }

    @Test
    void aRepeatingRunStartsOnlyInTheAllowedHours() throws PersistenceException {
        window = ScheduleWindow.of("Asia/Kolkata", 0, 9);
        now = Instant.parse("2026-12-07T01:00:00Z");
        String inside = RunStore.createRepeating(resolver(), AuditFixtures.usage("team"), "weekly", now).getId();
        step(inside, AuditStage.PREPARE);
        assertEquals(RunState.RUNNING, run(inside).getState());
        pipeline.abandon(resolver(), inside, "done with it");
        now = Instant.parse("2026-12-07T08:00:00Z");
        String outside = RunStore.createRepeating(resolver(), AuditFixtures.usage("team"), "weekly", now).getId();
        step(outside, AuditStage.PREPARE);
        assertEquals(RunState.REJECTED, run(outside).getState());
        assertTrue(run(outside).getMessage().startsWith("Not started: a repeating audit starts only in the allowed hours"),
                run(outside).getMessage());
        assertNull(lock());
        // a run a person starts at once is not held to the hours
        String byHand = newRun();
        step(byHand, AuditStage.PREPARE);
        assertEquals(RunState.RUNNING, run(byHand).getState());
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

    private void writeResults(String id) {
        try {
            for (String name : new String[] {"analysis.json.gz", "summary.json.gz", "reuse-data/facts.json.gz",
                    "stage-data/x.json.gz"}) {
                RunFiles.write(resolver(), id, name, "x");
            }
            RunFiles.writeBinary(resolver(), id, "Business-Summary.xlsx", "application/octet-stream",
                    new java.io.ByteArrayInputStream(new byte[1]));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<String> files(String id) {
        List<String> names = new java.util.ArrayList<String>();
        for (org.apache.sling.api.resource.Resource child : resolver().getResource(RunStore.ROOT + "/" + id).getChildren()) {
            names.add(child.getName());
        }
        java.util.Collections.sort(names);
        return names;
    }

    @Test
    void aRunThatEndsUnsuccessfullyKeepsNoResultsOnlyItsSettings() throws PersistenceException {
        final String id = newRun();
        step(id, AuditStage.PREPARE);
        writeResults(id);
        RunStore.requestStop(resolver(), id, "lead1");
        step(id, run(id).getStage());
        assertEquals(RunState.STOPPED, run(id).getState());
        assertEquals(Collections.singletonList(AuditSettings.RUN_FILE), files(id));
    }

    @Test
    void aSuccessfulRunKeepsItsResults() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        writeResults(id);
        while (!run(id).getState().isFinished()) {
            step(id, run(id).getStage());
        }
        assertEquals(RunState.SUCCEEDED, run(id).getState());
        assertTrue(files(id).containsAll(java.util.Arrays.asList("Business-Summary.xlsx", "analysis.json.gz", "reuse-data",
                "summary.json.gz")));
        assertTrue(!files(id).contains("stage-data"));
    }

    @Test
    void aStageThatRunsOutOfMemoryFailsTheRunAtOnceAndFreesTheLock() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        duringWork = () -> {
            writeResults(id);
            throw new OutOfMemoryError("test");
        };
        assertEquals(StagePipeline.Outcome.DONE, step(id, run(id).getStage()));
        assertEquals(RunState.FAILED, run(id).getState());
        assertEquals("Stopped: too large for one run, choose fewer projects or smaller folders.", run(id).getMessage());
        assertNull(AuditGate.holder(resolver()));
        assertEquals(Collections.singletonList(AuditSettings.RUN_FILE), files(id));
    }

    @Test
    void otherErrorsAreNotSwallowed() throws PersistenceException {
        String id = newRun();
        step(id, AuditStage.PREPARE);
        duringWork = () -> {
            throw new StackOverflowError("test");
        };
        org.junit.jupiter.api.Assertions.assertThrows(StackOverflowError.class, () -> step(id, run(id).getStage()));
    }

    private String claim() {
        return resolver().getResource(AuditGate.PATH).getValueMap().get("scheduledRunId", String.class);
    }

    private String newScheduledRun() throws PersistenceException {
        return RunStore.createScheduled(resolver(), AuditFixtures.usage("author1"), now, now).getId();
    }

    @Test
    void thePlaceForAScheduledRunIsGivenBackWhenItStarts() throws PersistenceException {
        String id = newScheduledRun();
        assertEquals(id, claim());
        assertNull(RunStore.createScheduled(resolver(), AuditFixtures.usage("author1"), now, now));
        step(id, AuditStage.PREPARE);
        assertEquals(RunState.RUNNING, run(id).getState());
        assertNull(claim());
    }

    @Test
    void thePlaceForAScheduledRunIsGivenBackWhenItIsCancelledRefusedOrGone() throws PersistenceException {
        String cancelled = newScheduledRun();
        RunStore.requestStop(resolver(), cancelled, "lead1");
        assertNull(claim());
        String refused = newScheduledRun();
        contentProblem = "no index.";
        step(refused, AuditStage.PREPARE);
        assertEquals(RunState.REJECTED, run(refused).getState());
        assertNull(claim());
        String deleted = newScheduledRun();
        RunStore.delete(resolver(), run(deleted));
        resolver().commit();
        assertNull(claim());
    }
}
