package com.dept.addons.core.audit.run;

import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditPause;
import com.dept.addons.core.audit.AuditPreflight;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.audit.ScheduleWindow;
import com.dept.addons.core.common.run.RunBudget;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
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
    /** A scheduled job may fire this much before its time; anything earlier is not the run's turn yet. */
    private static final Duration EARLY = Duration.ofMinutes(1);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private static final String SWITCHED_OFF = "Stopped: Component Audit was switched off.";
    private static final String TOO_LARGE = "Stopped: too large for one run, choose fewer projects or smaller folders.";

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

    /** What the prepare stage asks about a derived run before it lets it in. */
    public interface DerivedCheck {

        /** Why the kept results the run names must not be used, in words for people; null when they may. */
        String problem(ResourceResolver resolver, AuditRun run, AuditRequest request, Instant now) throws Exception;
    }

    /** The settings of this environment that the pipeline obeys. */
    public static final class Rules {
        final boolean enabled;
        final RunCap cap;
        final Duration maxRunTime;
        final Duration staleAfter;
        final ScheduleWindow window;
        /** Asked again and again while a stage works: true once the add-on was switched off. */
        final BooleanSupplier switchedOff;
        /** True while the add-on itself is stopping: the stage is left undone, to be repeated. */
        final BooleanSupplier interrupted;

        public Rules(boolean enabled, RunCap cap, Duration maxRunTime, Duration staleAfter, ScheduleWindow window) {
            this(enabled, cap, maxRunTime, staleAfter, window, never(), never());
        }

        private Rules(boolean enabled, RunCap cap, Duration maxRunTime, Duration staleAfter, ScheduleWindow window,
                BooleanSupplier switchedOff, BooleanSupplier interrupted) {
            this.interrupted = interrupted;
            this.enabled = enabled;
            this.cap = cap;
            this.maxRunTime = maxRunTime;
            this.staleAfter = staleAfter;
            this.window = window;
            this.switchedOff = switchedOff;
        }

        /** These rules, with a look at the on/off switch while a stage is running. */
        public Rules watching(BooleanSupplier offNow) {
            return new Rules(enabled, cap, maxRunTime, staleAfter, window, offNow, interrupted);
        }

        /** These rules, with a look at whether the add-on is stopping while a stage is running. */
        public Rules interruptedBy(BooleanSupplier stopping) {
            return new Rules(enabled, cap, maxRunTime, staleAfter, window, switchedOff, stopping);
        }

        private static BooleanSupplier never() {
            return new BooleanSupplier() {
                @Override
                public boolean getAsBoolean() {
                    return false;
                }
            };
        }
    }

    private final StageQueue queue;
    private final RunNotifier notifier;
    private final StageWork work;
    private final ContentCheck contentCheck;
    private final FailureAlert failureAlert;
    private final DerivedCheck derivedCheck;
    private final Clock clock;

    /** A pipeline that lets no derived run in: for callers that only close runs or never start one. */
    public StagePipeline(StageQueue queue, RunNotifier notifier, StageWork work, ContentCheck contentCheck, FailureAlert failureAlert,
            Clock clock) {
        this(queue, notifier, work, contentCheck, failureAlert, null, clock);
    }

    public StagePipeline(StageQueue queue, RunNotifier notifier, StageWork work, ContentCheck contentCheck, FailureAlert failureAlert,
            DerivedCheck derivedCheck, Clock clock) {
        this.derivedCheck = derivedCheck;
        this.queue = queue;
        this.failureAlert = failureAlert;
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
            // a failure while the add-on stops says nothing about the run
            if (!lastAttempt || rules.interrupted.getAsBoolean()) {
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
            return end(resolver, run, RunState.STOPPED, SWITCHED_OFF);
        }
        if (stopWanted(run, jobStopped)) {
            return stopped(resolver, run);
        }

        Instant now = clock.instant();
        if (run.getState() == RunState.SCHEDULED) {
            Instant due = run.getScheduledFor();
            if (due == null) {
                return end(resolver, run, RunState.FAILED, "The record of this run is damaged.");
            }
            if (now.isBefore(due.minus(EARLY))) {
                return Outcome.DONE;
            }
            if (!rules.window.allows(now)) {
                return end(resolver, run, RunState.REJECTED, "Not started: it was due on " + rules.window.format(due)
                        + " but could only start later, outside the allowed hours (" + rules.window.describe() + "). Schedule it again.");
            }
        }

        if (stage == AuditStage.PREPARE && run.getRepeating() != null && !rules.window.allows(now)) {
            return end(resolver, run, RunState.REJECTED, "Not started: a repeating audit starts only in the allowed hours ("
                    + rules.window.describe() + "). Change its timetable.");
        }

        AuditRequest request = run.getRequest(AuditLimits.DEFAULTS);
        boolean derived = run.getBasedOnRunId() != null;
        if (!run.getPlan(request).contains(stage)) {
            // above all: a derived run never reaches a stage that reads the repository
            return end(resolver, run, RunState.FAILED, "The record of this run is damaged.");
        }
        if (stage == AuditStage.PREPARE) {
            String problem = derived ? derivedProblem(resolver, run, request, now) : readingProblem(resolver, request);
            // a second reading run meets the lock and the run limit; a derived run is not counted, so it is looked at here too
            if (problem == null && derived && askedBefore(resolver, run, request, rules, now)) {
                problem = "the same audit is already queued or running.";
            }
            if (problem != null) {
                return end(resolver, RunStore.find(resolver, runId), RunState.REJECTED, "Not started: " + problem);
            }
            AuditGate.Result gate = derived ? AuditGate.enterWithoutCounting(resolver, runId, rules.staleAfter, now)
                    : AuditGate.enter(resolver, runId, rules.cap, rules.staleAfter, now);
            if (gate.outcome != AuditGate.Outcome.ENTERED) {
                run = RunStore.find(resolver, runId);
                run.nextAllowedAt(gate.nextAllowedAt);
                return end(resolver, run, RunState.REJECTED, refusal(gate, rules.cap));
            }
            run = RunStore.find(resolver, runId);
            run.started(now);
            AuditGate.releaseScheduled(resolver, runId);
            if (derived) {
                // also done by whoever stored the run; the clean-up must keep the source whatever happened then
                run.sourceRunIds(Collections.singletonList(run.getBasedOnRunId()));
            } else {
                // which version read the content decides whether later runs may reuse it
                run.addonVersion(AddonVersion.current());
            }
            resolver.commit();
            // from here on the run works with this copy, whatever someone saves in the console meanwhile
            FrozenSettings.freeze(resolver, runId);
        } else if (run.getState() != RunState.RUNNING || !AuditGate.holds(resolver, runId)
                || derived != AuditGate.heldWithoutCounting(resolver)) {
            return end(resolver, run, RunState.FAILED, "Stopped: this run no longer held its place.");
        } else if (run.getStartedAt() == null || run.getStartedAt().plus(rules.maxRunTime).isBefore(now)) {
            return end(resolver, run, RunState.FAILED, "Stopped: the run took longer than " + rules.maxRunTime.toMinutes() + " minutes.");
        }

        if (stage != AuditStage.PREPARE && stage != AuditStage.FINALISE) {
            final ResourceResolver same = resolver;
            final BooleanSupplier switchedOff = rules.switchedOff;
            final BooleanSupplier interrupted = rules.interrupted;
            try {
                work.run(resolver, runId, stage, request, new BooleanSupplier() {
                    @Override
                    public boolean getAsBoolean() {
                        same.refresh();
                        AuditRun current = RunStore.find(same, runId);
                        return current == null || stopWanted(current, jobStopped) || switchedOff.getAsBoolean()
                                || interrupted.getAsBoolean();
                    }
                });
            } catch (RunBudget.Aborted e) {
                if (interrupted.getAsBoolean()) {
                    resolver.revert();
                    return Outcome.RETRY;
                }
                resolver.revert();
                resolver.refresh();
                AuditRun current = RunStore.find(resolver, runId);
                boolean open = current != null && !current.getState().isFinished();
                if (open && e.reason() != RunBudget.Reason.CANCELLED) {
                    return end(resolver, current, RunState.FAILED, "Stopped: " + e.getMessage() + ".");
                }
                // cut short without anyone asking for it (an interrupted thread): the stage is not done, so repeat it
                if (open && !stopWanted(current, jobStopped) && !rules.switchedOff.getAsBoolean()) {
                    throw e;
                }
            } catch (OutOfMemoryError e) {
                // the stage's data is out of reach by now, and trying again would run out again; other errors pass through
                LOG.error("Audit run {} ran out of memory in stage {}", runId, stage.getId(), e);
                resolver.revert();
                resolver.refresh();
                AuditRun current = RunStore.find(resolver, runId);
                if (current != null && !current.getState().isFinished()) {
                    return end(resolver, current, RunState.FAILED, TOO_LARGE);
                }
            }
        }

        // a stage that was cut short may have returned early: it is not done, so nothing follows it yet
        if (rules.interrupted.getAsBoolean()) {
            resolver.revert();
            return Outcome.RETRY;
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
        if (rules.switchedOff.getAsBoolean()) {
            return end(resolver, run, RunState.STOPPED, SWITCHED_OFF);
        }
        if (stopWanted(run, jobStopped)) {
            return stopped(resolver, run);
        }
        if (stage == AuditStage.FINALISE) {
            return end(resolver, run, RunState.SUCCEEDED, "Finished.");
        }
        List<AuditStage> plan = run.getPlan(request);
        int at = plan.indexOf(stage);
        if (at < 0 || at + 1 >= plan.size()) {
            return end(resolver, run, RunState.FAILED, "The record of this run is damaged.");
        }
        AuditStage next = plan.get(at + 1);
        run.advance(stage, next, clock.instant());
        resolver.commit();
        return queued(resolver, run, next, lastAttempt);
    }

    /** Why a run that reads the repository must not start, or null. */
    private String readingProblem(ResourceResolver resolver, AuditRequest request) throws Exception {
        List<ValidationIssue> issues = AuditPreflight.check(resolver, request, AuditLimits.DEFAULTS);
        return issues.isEmpty() ? contentCheck.problem(resolver, request) : issues.get(0).message;
    }

    /** Why a derived run must not start, or null. Nothing of the content is looked at. */
    private String derivedProblem(ResourceResolver resolver, AuditRun run, AuditRequest request, Instant now) throws Exception {
        return derivedCheck == null ? "earlier results cannot be used here." : derivedCheck.problem(resolver, run, request, now);
    }

    /** True when a run stored before this one, still waiting or running, asks the same question. */
    private static boolean askedBefore(ResourceResolver resolver, AuditRun run, AuditRequest request, Rules rules, Instant now) {
        for (AuditRun other : RunStore.activeAsking(resolver, request)) {
            if (other.getId().equals(run.getId())) {
                return false;
            }
            // a running one is for the gate to judge; a lost one holds nobody up
            if (other.getState() == RunState.QUEUED && other.getUpdatedAt() != null
                    && other.getUpdatedAt().plus(rules.staleAfter).isAfter(now)) {
                return true;
            }
        }
        return false;
    }

    /** A repeated job of an earlier stage: if it is the one just before the expected stage, that stage's job may be lost. */
    private Outcome requeueIfLost(ResourceResolver resolver, AuditRun run, AuditStage stage, boolean lastAttempt) {
        List<AuditStage> plan = run.getPlan(run.getRequest(AuditLimits.DEFAULTS));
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
        String how = run.getState() == RunState.SCHEDULED ? "Cancelled" : "Stopped";
        return end(resolver, run, RunState.STOPPED, by == null ? how + " by the server." : how + " by " + by + ".");
    }

    private Outcome end(ResourceResolver resolver, AuditRun run, RunState state, String message) throws PersistenceException {
        Instant now = clock.instant();
        run.finish(state, message, now);
        if (state == RunState.SUCCEEDED) {
            RunFiles.deleteStageData(resolver, run.getId());
        } else {
            // a run that did not succeed offers nothing, also not what it had already written
            RunFiles.deleteResults(resolver, run.getId());
        }
        AuditGate.releaseScheduled(resolver, run.getId());
        // in the same save as the outcome, so a run is counted exactly once
        if (state == RunState.FAILED) {
            AuditPause.noteFailure(resolver, run.getId(), message, now);
        } else if (state == RunState.SUCCEEDED) {
            AuditPause.noteSuccess(resolver);
        }
        resolver.commit();
        LOG.info("Audit run {}: {} ({})", run.getId(), state, message);
        settle(resolver, run);
        raiseAlertIfDue(resolver);
        return Outcome.DONE;
    }

    /** Tells the administrators about a pause once; called again later if it could not be done. */
    void raiseAlertIfDue(ResourceResolver resolver) {
        resolver.refresh();
        AuditPause.State pause = AuditPause.read(resolver);
        if (failureAlert == null || !pause.paused || pause.alert != null || !AuditPause.claimAlert(resolver, clock.instant())) {
            return;
        }
        LOG.error("Component Audit is paused after {} failed runs; an audit administrator must resume it", Integer.valueOf(pause.failures.size()));
        try {
            AuditPause.alertRaised(resolver, failureAlert.raise(resolver, pause));
        } catch (RunNotifier.NotificationException | PersistenceException e) {
            LOG.warn("The audit administrators could not be told about the pause; the daily clean-up tries again", e);
            resolver.revert();
            try {
                AuditPause.releaseAlert(resolver);
            } catch (PersistenceException again) {
                LOG.warn("The pause alert stays marked as being sent for a few minutes", again);
                resolver.revert();
            }
        }
    }

    /** Removes what was sent about a run that is about to be deleted. */
    void withdrawNotifications(ResourceResolver resolver, AuditRun run) {
        List<String> sent = run.getNotificationIds();
        if (sent != null && !sent.isEmpty()) {
            notifier.withdraw(resolver, sent);
        }
    }

    /** What every finished run needs, done once however often it is called: the lock is free and people were told. */
    private void settle(ResourceResolver resolver, AuditRun run) {
        String runId = run.getId();
        AuditGate.release(resolver, runId);
        tell(resolver, runId);
        AuditRun current = RunStore.find(resolver, runId);
        // a run whose email has a state was handled already
        if (current != null && current.getState() == RunState.SUCCEEDED && current.getEmailState() == null) {
            try {
                notifier.runSucceeded(resolver, current);
            } catch (Exception | LinkageError e) {
                LOG.warn("Audit run {}: what follows a successful run could not be started", runId, e);
                resolver.revert();
            }
        }
    }

    /**
     * Sends the one notification of a finished run, however often and from however many places it is called. The run is
     * marked and saved before anything is sent: of two callers at once the repository lets only one save its mark, and when
     * the outcome of the sending cannot be saved afterwards, the mark still prevents a second message. A message that could
     * not be sent takes the mark away again, so a later call tries once more.
     */
    void tell(ResourceResolver resolver, String runId) {
        resolver.refresh();
        AuditRun run = RunStore.find(resolver, runId);
        if (run == null || !run.getState().isFinished() || run.getNotificationIds() != null || run.isNotificationClaimed()) {
            return;
        }
        try {
            run.claimNotification(UUID.randomUUID().toString());
            resolver.commit();
        } catch (PersistenceException e) {
            LOG.warn("Audit run {}: the notification is left to whoever else is sending it, or to a later attempt", runId, e);
            resolver.revert();
            return;
        }
        try {
            List<String> sent = null;
            String problem = null;
            try {
                sent = notifier.runFinished(resolver, RunStore.find(resolver, runId));
            } catch (RunNotifier.NotificationException e) {
                LOG.warn("Audit run {}: the notification could not be sent", runId, e);
                problem = e.getMessage();
            } catch (RuntimeException | LinkageError e) {
                LOG.warn("Audit run {}: the notification could not be sent", runId, e);
                problem = "The Inbox notification could not be sent.";
            }
            if (problem != null) {
                resolver.revert();
            }
            resolver.refresh();
            run = RunStore.find(resolver, runId);
            if (run == null) {
                return;
            }
            if (problem == null) {
                run.notified(sent);
            } else {
                run.releaseNotification();
                run.notificationFailed(problem);
            }
            resolver.commit();
        } catch (PersistenceException e) {
            LOG.warn("Audit run {}: the record of the notification could not be saved", runId, e);
            resolver.revert();
        }
    }

    private static String refusal(AuditGate.Result gate, RunCap cap) {
        switch (gate.outcome) {
            case PAUSED:
                return "Not started: audits are paused after repeated failures. An audit administrator must resume them.";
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
