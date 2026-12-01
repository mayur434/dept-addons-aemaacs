package com.dept.addons.core.audit.job;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.day.cq.wcm.msm.api.LiveRelationshipManager;
import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditRunCap;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.AuditScheduleRules;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.mail.EmailSetup;
import com.dept.addons.core.audit.reuse.Reuse;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StagePipeline;
import com.dept.addons.core.common.run.RunBudget;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.sling.event.jobs.Job;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.event.jobs.consumer.JobExecutionContext;
import org.apache.sling.testing.mock.osgi.MockOsgi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.osgi.framework.ServiceRegistration;

@ExtendWith(AemContextExtension.class)
class SwitchOffTest {

    private static final String OFF = "Stopped: Component Audit was switched off.";

    private final AemContext context = new AemContext();
    private ServiceRegistration<AuditStatus> registered;

    /** What a change of the configuration does: the service goes, and a new instance takes its place. */
    private void switchTo(String enabled) {
        if (registered != null) {
            registered.unregister();
        }
        AuditStatus status = new AuditStatus();
        MockOsgi.injectServices(status, context.bundleContext());
        MockOsgi.activate(status, context.bundleContext(), Collections.<String, Object>singletonMap("enabled", enabled));
        registered = context.bundleContext().registerService(AuditStatus.class, status, null);
    }

    @Test
    void theWatchSeesTheInstanceThatReplacedTheOneTheJobStartedWith() {
        context.runMode("author");
        switchTo("true");
        SwitchWatch watch = SwitchWatch.of(context.bundleContext());
        assertFalse(watch.getAsBoolean());
        switchTo("true");
        assertFalse(watch.getAsBoolean());
        switchTo("false");
        assertTrue(watch.getAsBoolean());
        switchTo("true");
        assertTrue(watch.getAsBoolean(), "a run that saw the switch off stops");
    }

    @Test
    void aSwitchThatIsMissingForAMomentIsNotOffButOneThatStaysAwayIs() {
        AtomicReference<Boolean> current = new AtomicReference<Boolean>();
        AtomicLong time = new AtomicLong();
        SwitchWatch watch = new SwitchWatch(current::get, time::get);
        assertFalse(watch.getAsBoolean());
        time.set(SwitchWatch.GRACE_MILLIS - 1);
        assertFalse(watch.getAsBoolean());
        current.set(Boolean.TRUE);
        assertFalse(watch.getAsBoolean());
        current.set(null);
        time.set(100000);
        assertFalse(watch.getAsBoolean(), "the time counts from when it went missing again");
        time.set(100000 + SwitchWatch.GRACE_MILLIS);
        assertTrue(watch.getAsBoolean());
    }

    @Test
    void aStageCutShortByTheSwitchEndsTheRunStopped() throws Exception {
        AuditFixtures.repository(context);
        AtomicBoolean off = new AtomicBoolean();
        List<Boolean> seen = new ArrayList<Boolean>();
        List<AuditStage> queued = new ArrayList<AuditStage>();
        StagePipeline pipeline = new StagePipeline((stage, id) -> queued.add(stage),
                (resolver, run) -> Collections.<String>emptyList(), (resolver, id, stage, request, stop) -> {
                    seen.add(stop.getAsBoolean());
                    off.set(true);
                    seen.add(stop.getAsBoolean());
                    RunBudget budget = RunBudget.standard(60000, 100).stopWhen(stop);
                    budget.cancel();
                    budget.checkpoint();
                }, (resolver, request) -> null, (resolver, pause) -> "alert", Clock.systemUTC());
        StagePipeline.Rules rules = new StagePipeline.Rules(true, com.dept.addons.core.audit.RunCap.of(10, 24),
                Duration.ofHours(2), Duration.ofHours(3), com.dept.addons.core.audit.ScheduleWindow.of("Asia/Kolkata", 0, 24))
                .watching(off::get);
        String id = RunStore.create(context.resourceResolver(), AuditFixtures.usage("author1"), Instant.now()).getId();
        pipeline.execute(context.resourceResolver(), id, AuditStage.PREPARE, rules, () -> false, false);
        assertEquals(StagePipeline.Outcome.DONE,
                pipeline.execute(context.resourceResolver(), id, AuditStage.COMPONENTS, rules, () -> false, false));
        AuditRun run = RunStore.find(context.resourceResolver(), id);
        assertEquals(java.util.Arrays.asList(false, true), seen);
        assertEquals(RunState.STOPPED, run.getState());
        assertEquals(OFF, run.getMessage());
        assertEquals(Collections.singletonList(AuditStage.COMPONENTS), queued, "nothing follows");
    }

    @Test
    void aStoppingBundleIsNoSwitchOff() {
        AtomicLong time = new AtomicLong();
        AtomicBoolean running = new AtomicBoolean(false);
        SwitchWatch watch = new SwitchWatch(() -> null, time::get, running::get);
        assertFalse(watch.getAsBoolean());
        time.set(SwitchWatch.GRACE_MILLIS * 10);
        assertFalse(watch.getAsBoolean());
        assertTrue(watch.interrupted().getAsBoolean());
        running.set(true);
        assertFalse(watch.interrupted().getAsBoolean());
    }

    /** A deployment or a restart while a stage works: the run stays as it is, and the stage is tried again. */
    @Test
    void aStageInterruptedByAStoppingBundleIsRepeatedAndTheRunGoesOn() throws Exception {
        AuditFixtures.repository(context);
        AtomicBoolean stopping = new AtomicBoolean();
        AtomicBoolean cut = new AtomicBoolean(true);
        List<AuditStage> queued = new ArrayList<AuditStage>();
        StagePipeline pipeline = new StagePipeline((stage, id) -> queued.add(stage),
                (resolver, run) -> Collections.<String>emptyList(), (resolver, id, stage, request, stop) -> {
                    if (cut.get()) {
                        stopping.set(true);
                        RunBudget budget = RunBudget.standard(60000, 100).stopWhen(stop);
                        budget.cancel();
                        budget.checkpoint();
                    }
                }, (resolver, request) -> null, (resolver, pause) -> "alert", Clock.systemUTC());
        StagePipeline.Rules rules = new StagePipeline.Rules(true, com.dept.addons.core.audit.RunCap.of(10, 24),
                Duration.ofHours(2), Duration.ofHours(3), com.dept.addons.core.audit.ScheduleWindow.of("Asia/Kolkata", 0, 24))
                .interruptedBy(stopping::get);
        String id = RunStore.create(context.resourceResolver(), AuditFixtures.usage("author1"), Instant.now()).getId();
        pipeline.execute(context.resourceResolver(), id, AuditStage.PREPARE, rules, () -> false, false);
        // even on the last attempt the interrupted run is not closed
        assertEquals(StagePipeline.Outcome.RETRY,
                pipeline.execute(context.resourceResolver(), id, AuditStage.COMPONENTS, rules, () -> false, true));
        assertEquals(RunState.RUNNING, RunStore.find(context.resourceResolver(), id).getState());
        assertEquals(Collections.singletonList(AuditStage.COMPONENTS), queued, "nothing follows");

        stopping.set(false);
        cut.set(false);
        assertEquals(StagePipeline.Outcome.DONE,
                pipeline.execute(context.resourceResolver(), id, AuditStage.COMPONENTS, rules, () -> false, false));
        assertEquals(2, queued.size());
    }

    private AuditStageJob job() {
        context.runMode("author");
        AuditFixtures.repository(context);
        JobManager jobs = mock(JobManager.class);
        when(jobs.addJob(anyString(), any())).thenReturn(mock(Job.class));
        context.registerService(JobManager.class, jobs);
        context.registerService(LiveRelationshipManager.class, mock(LiveRelationshipManager.class));
        switchTo("true");
        context.registerInjectActivateService(new AuditRunCap());
        context.registerInjectActivateService(new AuditRuntime());
        context.registerInjectActivateService(new AuditScheduleRules());
        context.registerInjectActivateService(new EmailSetup());
        return context.registerInjectActivateService(new AuditStageJob());
    }

    private AuditRun process(AuditStageJob job, String id, AuditStage stage, JobExecutionContext execution) {
        Job message = mock(Job.class);
        when(message.getTopic()).thenReturn(stage.getTopic());
        when(message.getProperty("runId", String.class)).thenReturn(id);
        when(message.getNumberOfRetries()).thenReturn(3);
        job.process(message, execution);
        context.resourceResolver().refresh();
        return RunStore.find(context.resourceResolver(), id);
    }

    private static AuditRequest code() {
        return AuditRequest.builder(AuditFocus.CODE_HEALTH, "author1").project("brand-a").build(AuditLimits.DEFAULTS);
    }

    @Test
    void switchingOffStopsAJobThatIsAlreadyRunning() throws Exception {
        AuditStageJob job = job();
        // enough nodes for the stage to look for a stop several times
        for (int i = 0; i < 500; i++) {
            context.create().resource("/apps/brand-a/components/more/c" + i,
                    Collections.<String, Object>singletonMap("jcr:primaryType", "cq:Component"));
        }
        context.resourceResolver().commit();
        String id = RunStore.create(context.resourceResolver(), code(), Instant.now()).getId();
        process(job, id, AuditStage.PREPARE, mock(JobExecutionContext.class, RETURNS_DEEP_STUBS));
        JobExecutionContext execution = mock(JobExecutionContext.class, RETURNS_DEEP_STUBS);
        AtomicInteger looks = new AtomicInteger();
        when(execution.isStopped()).thenAnswer(call -> {
            // the first look is before the stage starts, the second while it works
            if (looks.incrementAndGet() == 2) {
                switchTo("false");
            }
            return false;
        });
        AuditRun run = process(job, id, AuditStage.COMPONENTS, execution);
        // one more when the pipeline asks why the stage ended; a stage that went on would have looked many times
        assertEquals(3, looks.get(), "the stage ended at the look that found the switch off");
        assertEquals(RunState.STOPPED, run.getState(), run.getMessage());
        assertEquals(OFF, run.getMessage());
    }

    @Test
    void theJobRunsADerivedRunFromStartToEnd() throws Exception {
        AuditStageJob job = job();
        String source = RunStore.create(context.resourceResolver(), code(), Instant.now()).getId();
        for (AuditStage stage : code().plan()) {
            process(job, source, stage, mock(JobExecutionContext.class, RETURNS_DEEP_STUBS));
        }
        assertEquals(RunState.SUCCEEDED, RunStore.find(context.resourceResolver(), source).getState());
        AuditRun derived = Reuse.createDerived(context.resourceResolver(), code(), source, Duration.ofDays(7), Instant.now());
        String id = derived.getId();
        for (AuditStage stage : derived.getPlan(code())) {
            derived = process(job, id, stage, mock(JobExecutionContext.class, RETURNS_DEEP_STUBS));
        }
        assertEquals(RunState.SUCCEEDED, derived.getState(), derived.getMessage());
        assertEquals(4, derived.getStageLog().size());
        assertNotNull(context.resourceResolver().getResource(RunStore.ROOT + "/" + id + "/analysis.json.gz"));
        assertNull(context.resourceResolver().getResource(RunStore.ROOT + "/" + id + "/reuse-data"));
    }
}
