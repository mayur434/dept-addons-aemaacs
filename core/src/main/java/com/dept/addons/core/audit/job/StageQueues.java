package com.dept.addons.core.audit.job;

import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.run.StagePipeline;
import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.event.jobs.ScheduledJobInfo;

/** Queues stage jobs. A job carries only the id of its run; everything else is read from the run's record. */
public final class StageQueues {

    /** The job property that names the run. */
    public static final String RUN_ID = "runId";

    private StageQueues() {
    }

    /** Asks Sling to queue the first stage of the run at the given time; the schedule survives restarts. */
    public static boolean schedule(JobManager jobs, String runId, Instant when) {
        return jobs.createJob(AuditStage.PREPARE.getTopic())
                .properties(Collections.<String, Object>singletonMap(RUN_ID, runId))
                .schedule().at(Date.from(when)).add() != null;
    }

    /** Removes the schedule of a run, if it has one. */
    @SuppressWarnings("unchecked")
    public static void unschedule(JobManager jobs, String runId) {
        for (ScheduledJobInfo scheduled : jobs.getScheduledJobs(AuditStage.PREPARE.getTopic(), 100,
                Collections.<String, Object>singletonMap(RUN_ID, runId))) {
            scheduled.unschedule();
        }
    }

    public static StagePipeline.StageQueue of(final JobManager jobs) {
        return new StagePipeline.StageQueue() {
            @Override
            public boolean add(AuditStage stage, String runId) {
                return jobs.addJob(stage.getTopic(), Collections.<String, Object>singletonMap(RUN_ID, runId)) != null;
            }
        };
    }
}
