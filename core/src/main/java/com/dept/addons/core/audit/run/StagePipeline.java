package com.dept.addons.core.audit.run;

import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditPreflight;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Moves a run from stage to stage. Each call handles one stage job. The record says which stage is expected, so a job that
 * arrives twice, or late, does nothing; and a job repeated after a restart that happened between saving the record and
 * queueing the next stage queues it again.
 */
public final class StagePipeline {

    private static final Logger LOG = LoggerFactory.getLogger(StagePipeline.class);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    /** What the job that called should report. */
    public enum Outcome {
        /** Nothing more to do for this job. */
        DONE,
        /** Try this job again. */
        RETRY,
        /** Give this job up: the run it belongs to is closed or gone. */
        DROP
    }

    /** Queues the job of a stage; false if it could not be queued. */
    public interface StageQueue {
        boolean add(AuditStage stage, String runId);
    }

    /** The settings of this environment that the pipeline obeys. */
    public static final class Rules {
        final boolean enabled;
        final RunCap cap;
        final Duration maxRunTime;
        final Duration staleAfter;

        public Rules(boolean enabled, RunCap cap, Duration maxRunTime, Duration staleAfter) {
            this.enabled = enabled;
            this.cap = cap;
            this.maxRunTime = maxRunTime;
            this.staleAfter = staleAfter;
        }
    }

    private final StageQueue queue;
    private final RunNotifier notifier;
    private final StageWork work;
    private final ContentCheck contentCheck;
    private final Clock clock;

    public StagePipeline(StageQueue queue, RunNotifier notifier, StageWork work, ContentCheck contentCheck, Clock clock) {
        this.queue = queue;
        this.notifier = notifier;
        this.work = work;
        this.contentCheck = contentCheck;
        this.clock = clock;
    }

    /**
     * @param resolver    the audit service resolver
     * @param jobStopped  true once the job itself was asked to stop
     * @param lastAttempt true if the job will not be tried again after this call
     */
    public Outcome execute(ResourceResolver resolver, String runId, AuditStage stage, Rules rules, BooleanSupplier jobStopped,
            boolean lastAttempt) {
        try {
            return step(resolver, runId, stage, rules, jobStopped, lastAttempt);
        } catch (Exception | LinkageError e) {
            LOG.error("Audit run {} failed in stage {} (reference {})", runId, stage.getId(), runId, e);
            resolver.revert();
            if (!lastAttempt) {
                return Outcome.RETRY;
            }
            abandon(resolver, runId, "Something went wrong on the server; nothing was changed. Reference: " + runId);
            return Outcome.DROP;
        }
    }

    private Outcome step(ResourceResolver resolver, final String runId, AuditStage stage, Rules rules, final BooleanSupplier jobStopped,
            boolean lastAttempt) throws Exception {
        resolver.refresh();
        AuditRun run = RunStore.find(resolver, runId);
        if (run == null) {
            AuditGate.release(resolver, runId);
            return Outcome.DROP;
        }
        if (run.getState().isFinished()) {
            settle(resolver, run);
            return Outcome.DONE;
        }
        AuditStage expected = run.getStage();
        if (expected == null) {
            return end(resolver, run, RunState.FAILED, "The record of this run is damaged.");
        }
        if (expected != stage) {
            return requeueIfLost(resolver, run, stage, lastAttempt);
        }
        if (!rules.enabled) {
            return end(resolver, run, RunState.STOPPED, "Stopped: Component Audit was switched off.");
        }
        if (stopWanted(run, jobStopped)) {
            return stopped(resolver, run);
        }

        AuditRequest request = run.getRequest(AuditLimits.DEFAULTS);
        Instant now = clock.instant();
        if (stage == AuditStage.PREPARE) {
            List<ValidationIssue> issues = AuditPreflight.check(resolver, request, AuditLimits.DEFAULTS);
            if (!issues.isEmpty()) {
                return end(resolver, run, RunState.FAILED, "Not started: " + issues.get(0).message);
            }
            String problem = contentCheck.problem(resolver, request);
            if (problem != null) {
                return end(resolver, run, RunState.FAILED, "Not started: " + problem);
            }
            AuditGate.Result gate = AuditGate.enter(resolver, runId, rules.cap, rules.staleAfter, now);
            if (gate.outcome != AuditGate.Outcome.ENTERED) {
                run = RunStore.find(resolver, runId);
                run.nextAllowedAt(gate.nextAllowedAt);
                return end(resolver, run, RunState.REJECTED, refusal(gate, rules.cap));
            }
            run = RunStore.find(resolver, runId);
            run.started(now);
            resolver.commit();
        } else if (run.getState() != RunState.RUNNING || !AuditGate.holds(resolver, runId)) {
            return end(resolver, run, RunState.FAILED, "Stopped: this run no longer held its place.");
        } else if (run.getStartedAt() == null || run.getStartedAt().plus(rules.maxRunTime).isBefore(now)) {
            return end(resolver, run, RunState.FAILED, "Stopped: the run took longer than " + rules.maxRunTime.toMinutes() + " minutes.");
        }

        if (stage != AuditStage.PREPARE && stage != AuditStage.FINALISE) {
            final ResourceResolver same = resolver;
            work.run(resolver, runId, stage, request, new BooleanSupplier() {
                @Override
                public boolean getAsBoolean() {
                    same.refresh();
                    AuditRun current = RunStore.find(same, runId);
                    return current == null || stopWanted(current, jobStopped);
                }
            });
        }

        // the stage may have taken long: look at the record again before changing it
        resolver.refresh();
        run = RunStore.find(resolver, runId);
        if (run == null) {
            AuditGate.release(resolver, runId);
            return Outcome.DROP;
        }
        if (run.getState().isFinished()) {
            settle(resolver, run);
            return Outcome.DONE;
        }
        if (stopWanted(run, jobStopped)) {
            return stopped(resolver, run);
        }
        if (stage == AuditStage.FINALISE) {
            return end(resolver, run, RunState.SUCCEEDED, "Finished.");
        }
        List<AuditStage> plan = request.plan();
        int at = plan.indexOf(stage);
        if (at < 0 || at + 1 >= plan.size()) {
            return end(resolver, run, RunState.FAILED, "The record of this run is damaged.");
        }
        AuditStage next = plan.get(at + 1);
        run.advance(stage, next, clock.instant());
        resolver.commit();
        return queued(resolver, run, next, lastAttempt);
    }

    /** A repeated job of an earlier stage: if it is the one just before the expected stage, that stage's job may be lost. */
    private Outcome requeueIfLost(ResourceResolver resolver, AuditRun run, AuditStage stage, boolean lastAttempt) {
        List<AuditStage> plan = run.getRequest(AuditLimits.DEFAULTS).plan();
        int at = plan.indexOf(stage);
        if (run.getState() == RunState.RUNNING && at >= 0 && at + 1 < plan.size() && plan.get(at + 1) == run.getStage()) {
            return queued(resolver, run, run.getStage(), lastAttempt);
        }
        return Outcome.DONE;
    }

    private Outcome queued(ResourceResolver resolver, AuditRun run, AuditStage next, boolean lastAttempt) {
        if (queue.add(next, run.getId())) {
            return Outcome.DONE;
        }
        if (!lastAttempt) {
            return Outcome.RETRY;
        }
        abandon(resolver, run.getId(), "The next step could not be queued.");
        return Outcome.DROP;
    }

    /** Closes a run that cannot continue. Safe to call for any run, at any time. */
    public void abandon(ResourceResolver resolver, String runId, String why) {
        try {
            resolver.refresh();
            AuditRun run = RunStore.find(resolver, runId);
            if (run == null) {
                AuditGate.release(resolver, runId);
            } else if (run.getState().isFinished()) {
                settle(resolver, run);
            } else {
                end(resolver, run, RunState.FAILED, why);
            }
        } catch (PersistenceException e) {
            LOG.error("Audit run {} could not be closed; the daily clean-up will try again", runId, e);
            resolver.revert();
        }
    }

    private static boolean stopWanted(AuditRun run, BooleanSupplier jobStopped) {
        return run.getStopRequestedBy() != null || jobStopped.getAsBoolean();
    }

    private Outcome stopped(ResourceResolver resolver, AuditRun run) throws PersistenceException {
        String by = run.getStopRequestedBy();
        return end(resolver, run, RunState.STOPPED, by == null ? "Stopped by the server." : "Stopped by " + by + ".");
    }

    private Outcome end(ResourceResolver resolver, AuditRun run, RunState state, String message) throws PersistenceException {
        run.finish(state, message, clock.instant());
        resolver.commit();
        LOG.info("Audit run {}: {} ({})", run.getId(), state, message);
        settle(resolver, run);
        return Outcome.DONE;
    }

    /** What every finished run needs, done once however often it is called: the lock is free and people were told. */
    private void settle(ResourceResolver resolver, AuditRun run) {
        String runId = run.getId();
        AuditGate.release(resolver, runId);
        AuditRun current = RunStore.find(resolver, runId);
        if (current == null || current.getNotificationIds() != null) {
            return;
        }
        try {
            try {
                current.notified(notifier.runFinished(resolver, current));
            } catch (RunNotifier.NotificationException e) {
                LOG.warn("Audit run {}: the notification could not be sent", runId, e);
                resolver.revert();
                current = RunStore.find(resolver, runId);
                current.notificationFailed(e.getMessage());
            }
            resolver.commit();
        } catch (PersistenceException e) {
            LOG.warn("Audit run {}: the record of the notification could not be saved", runId, e);
            resolver.revert();
        }
    }

    private static String refusal(AuditGate.Result gate, RunCap cap) {
        switch (gate.outcome) {
            case BUSY:
                return "Not started: another audit is running.";
            case LIMIT_REACHED:
                return "Not started: the limit of " + cap.describe() + " is reached. The next run is allowed from "
                        + WHEN.format(gate.nextAllowedAt) + ".";
            default:
                return "Not started: the audit could not be started. Try again.";
        }
    }
}
