package com.dept.addons.core.audit.job;

import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.run.StagePipeline;
import java.util.Collections;
import org.apache.sling.event.jobs.JobManager;

/** Queues stage jobs. A job carries only the id of its run; everything else is read from the run's record. */
public final class StageQueues {

    /** The job property that names the run. */
    public static final String RUN_ID = "runId";

    private StageQueues() {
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
