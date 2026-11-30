package com.dept.addons.core.audit.run;

import com.dept.addons.core.audit.AuditGate;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * Keeps the repository healthy: removes the runs people asked to delete (with their Inbox notifications) and old run
 * records and incident records, closes runs that stopped reporting, frees a lock left behind and tells the administrators
 * about a pause they have not heard of. It reads known paths only, and removes a limited number of records per call.
 */
public final class Housekeeping {

    /** Where the details of pauses are stored. */
    public static final String INCIDENTS = "/var/dept-addons/audit/incidents";

    static final int MAX_DELETIONS = 100;
    static final int SAVE_EVERY = 20;

    private Housekeeping() {
    }

    public static final class Report {
        public int closed;
        public int deleted;
        public boolean lockFreed;

        @Override
        public String toString() {
            return "closed " + closed + " lost run(s), deleted " + deleted + " old record(s)" + (lockFreed ? ", freed a lock" : "");
        }
    }

    /**
     * @param keepRuns how many finished runs to keep, newest first
     * @param keepFor  how long to keep a finished run at most
     */
    public static Report run(ResourceResolver resolver, StagePipeline pipeline, int keepRuns, Duration keepFor, Duration staleAfter,
            Instant now) throws PersistenceException {
        Report report = new Report();
        resolver.refresh();
        for (AuditRun run : RunStore.list(resolver)) {
            if (run.getDeleteRequestedBy() != null && run.getState().isFinished() && report.deleted < MAX_DELETIONS) {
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
        List<AuditRun> runs = RunStore.list(resolver);
        int finished = 0;
        for (AuditRun run : runs) {
            if (!run.getState().isFinished() || run.getId().equals(holder)) {
                continue;
            }
            finished++;
            Instant ended = run.getFinishedAt();
            boolean tooOld = ended == null || ended.plus(keepFor).isBefore(now);
            if ((finished > keepRuns || tooOld) && report.deleted < MAX_DELETIONS) {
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
                if (created != null && Instant.ofEpochMilli(created.longValue()).plus(keepFor).isBefore(now)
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
}
