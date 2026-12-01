package com.dept.addons.core.audit.run;

import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.settings.AuditSettingsStore;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * Keeps the repository healthy: removes the runs people asked to delete (with their Inbox notifications) and old run
 * records and incident records, closes runs that stopped reporting and emails that never reported, frees a lock left behind
 * sends a notification that could not be sent before,
 * and tells the administrators about a pause they have not heard of. It reads known paths only, and removes a limited number
 * of records per call. A run that a queued or running run still needs ({@link #needed}) is never removed.
 * <p>
 * "Keep N runs" is counted in three separate allowances of N each, so that runs of one kind never push out another: successful
 * runs that read the content, successful derived runs, and runs that failed, were stopped or were refused.
 */
public final class Housekeeping {

    /** Where the details of pauses are stored. */
    public static final String INCIDENTS = "/var/dept-addons/audit/incidents";

    static final int MAX_DELETIONS = 100;
    static final int SAVE_EVERY = 20;
    /** How long after a run ended a missing notification is still sent. */
    static final Duration TELL_FOR = Duration.ofDays(2);

    private Housekeeping() {
    }

    public static final class Report {
        public int closed;
        public int deleted;
        public boolean lockFreed;
        public int emailsClosed;

        @Override
        public String toString() {
            return "closed " + closed + " lost run(s), deleted " + deleted + " old record(s)" + (lockFreed ? ", freed a lock" : "")
                    + (emailsClosed > 0 ? ", gave up on " + emailsClosed + " email(s)" : "");
        }
    }

    /**
     * @param keepRuns how many finished runs of each kind to keep, last ended first, while the audit settings say nothing
     * @param keepFor  how long to keep a finished run at most, while the audit settings say nothing
     */
    public static Report run(ResourceResolver resolver, StagePipeline pipeline, int keepRuns, Duration keepFor, Duration staleAfter,
            Instant now) throws PersistenceException {
        Report report = new Report();
        resolver.refresh();
        AuditSettingsStore.Retention saved = AuditSettingsStore.retention(resolver);
        int kept = saved.keepRuns == null ? keepRuns : saved.keepRuns.intValue();
        Duration age = saved.keepDays == null ? keepFor : Duration.ofDays(saved.keepDays.intValue());
        List<AuditRun> all = RunStore.list(resolver);
        Set<String> wanted = needed(all);
        for (AuditRun run : all) {
            if (run.getDeleteRequestedBy() != null && run.getState().isFinished() && !wanted.contains(run.getId())
                    && report.deleted < MAX_DELETIONS) {
                pipeline.withdrawNotifications(resolver, run);
                RunStore.delete(resolver, run);
                resolver.commit();
                report.deleted++;
            }
        }

        resolver.refresh();
        for (AuditRun run : RunStore.list(resolver)) {
            // a scheduled run is only late once its time has passed
            Instant touched = run.getState() == RunState.SCHEDULED ? run.getScheduledFor() : run.getUpdatedAt();
            if (!run.getState().isFinished() && (touched == null || touched.plus(staleAfter).isBefore(now))) {
                pipeline.abandon(resolver, run.getId(), "The run did not finish: the server stopped reporting on it.");
                report.closed++;
            }
        }

        // a run whose notification could not be sent, or was never tried, while that news is still worth having
        resolver.refresh();
        for (AuditRun run : RunStore.list(resolver)) {
            Instant ended = run.getFinishedAt();
            if (ended != null && ended.plus(TELL_FOR).isAfter(now)) {
                pipeline.tell(resolver, run.getId());
            }
        }

        resolver.refresh();
        String holder = AuditGate.holder(resolver);
        if (holder != null) {
            AuditRun held = RunStore.find(resolver, holder);
            if (held == null || held.getState().isFinished()) {
                report.lockFreed = AuditGate.release(resolver, holder);
                holder = report.lockFreed ? null : holder;
            }
        }

        resolver.refresh();
        for (AuditRun run : RunStore.list(resolver)) {
            EmailState email = run.getEmailState();
            if ((email == EmailState.REQUESTED || email == EmailState.SENDING)
                    && (run.getEmailAt() == null || run.getEmailAt().plus(staleAfter).isBefore(now))) {
                EmailRecord.failed(resolver, run.getId(), email == EmailState.SENDING
                        ? "It is not known whether the email was sent: sending did not finish."
                        : "Not emailed: the email workflow never ran.", now);
                report.emailsClosed++;
            }
        }

        resolver.refresh();
        List<AuditRun> runs = lastEndedFirst(RunStore.list(resolver));
        wanted = needed(runs);
        Map<Allowance, Integer> finished = new EnumMap<Allowance, Integer>(Allowance.class);
        for (AuditRun run : runs) {
            if (!run.getState().isFinished() || run.getId().equals(holder)) {
                continue;
            }
            Allowance allowance = Allowance.of(run);
            int position = finished.containsKey(allowance) ? finished.get(allowance).intValue() + 1 : 1;
            finished.put(allowance, Integer.valueOf(position));
            Instant ended = run.getFinishedAt();
            boolean tooOld = ended == null || ended.plus(age).isBefore(now);
            if ((position > kept || tooOld) && !wanted.contains(run.getId()) && report.deleted < MAX_DELETIONS) {
                RunStore.delete(resolver, run);
                report.deleted++;
                if (report.deleted % SAVE_EVERY == 0) {
                    resolver.commit();
                }
            }
        }
        Resource incidents = resolver.getResource(INCIDENTS);
        if (incidents != null) {
            for (Resource incident : incidents.getChildren()) {
                Long created = incident.getValueMap().get("createdAt", Long.class);
                if (created != null && Instant.ofEpochMilli(created.longValue()).plus(age).isBefore(now)
                        && report.deleted < MAX_DELETIONS) {
                    resolver.delete(incident);
                    report.deleted++;
                }
            }
        }
        if (resolver.hasChanges()) {
            resolver.commit();
        }
        pipeline.raiseAlertIfDue(resolver);
        return report;
    }

    /** The kinds of finished runs that are counted apart. */
    private enum Allowance {
        READ, DERIVED, UNSUCCESSFUL;

        static Allowance of(AuditRun run) {
            if (run.getState() != RunState.SUCCEEDED) {
                return UNSUCCESSFUL;
            }
            return run.getBasedOnRunId() == null ? READ : DERIVED;
        }
    }

    /** By the time they ended: a scheduled run may end long after runs that were stored later. */
    private static List<AuditRun> lastEndedFirst(List<AuditRun> runs) {
        List<AuditRun> sorted = new ArrayList<AuditRun>(runs);
        Collections.sort(sorted, new Comparator<AuditRun>() {
            @Override
            public int compare(AuditRun a, AuditRun b) {
                Instant first = a.getFinishedAt() == null ? Instant.EPOCH : a.getFinishedAt();
                Instant second = b.getFinishedAt() == null ? Instant.EPOCH : b.getFinishedAt();
                return second.compareTo(first);
            }
        });
        return sorted;
    }

    /**
     * The runs that must stay for now: those an unfinished run names as its source, and, while a run is queued or running,
     * every successful run that shares a project with it, because it may compare with it or reuse its results.
     */
    static Set<String> needed(List<AuditRun> runs) {
        Set<String> needed = new HashSet<String>();
        Set<String> busy = new HashSet<String>();
        for (AuditRun run : runs) {
            if (!run.getState().isFinished()) {
                needed.addAll(run.getSourceRunIds());
                // a derived run names its source from the moment it is stored
                if (run.getBasedOnRunId() != null) {
                    needed.add(run.getBasedOnRunId());
                }
                if (run.getState() != RunState.SCHEDULED) {
                    busy.addAll(StorageUsage.projectsOf(run));
                }
            }
        }
        for (AuditRun run : runs) {
            if (run.getState() == RunState.SUCCEEDED && !Collections.disjoint(busy, StorageUsage.projectsOf(run))) {
                needed.add(run.getId());
            }
        }
        return needed;
    }
}
