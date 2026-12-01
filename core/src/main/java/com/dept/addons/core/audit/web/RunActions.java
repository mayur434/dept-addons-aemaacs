package com.dept.addons.core.audit.web;

import com.dept.addons.core.audit.AuditPause;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.job.AuditHousekeepingJob;
import com.dept.addons.core.audit.job.StageQueues;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import java.io.IOException;
import java.util.Collections;
import org.apache.sling.api.SlingHttpServletRequest;
import org.apache.sling.api.SlingHttpServletResponse;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.event.jobs.JobManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What an audit administrator does to stored runs: stop or cancel, delete, and resume after a pause. */
final class RunActions {

    private static final Logger LOG = LoggerFactory.getLogger(RunActions.class);
    private static final String NO_RUN = "There is no such run.";

    private final JobManager jobManager;

    RunActions(JobManager jobManager) {
        this.jobManager = jobManager;
    }

    void stop(SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service)
            throws IOException, PersistenceException {
        String runId = request.getParameter("runId");
        AuditRun run = RunStore.find(service, runId);
        if (run == null) {
            Responses.message(response, 404, NO_RUN);
            return;
        }
        boolean scheduled = run.getState() == RunState.SCHEDULED;
        String user = request.getResourceResolver().getUserID();
        if (!RunStore.requestStop(service, runId, user)) {
            Responses.message(response, 409, "This run is already finished.");
            return;
        }
        LOG.info("Audit run {}: stop asked for by {}", runId, user);
        if (scheduled) {
            StageQueues.unschedule(jobManager, runId);
            // queued now, so the run is closed and its requester told in the background
            if (!StageQueues.of(jobManager).add(AuditStage.PREPARE, runId)) {
                NewRunApi.closer(jobManager).abandon(service, runId, "The cancelled audit could not be closed in the background.");
            }
            Responses.message(response, 202, "The scheduled audit is cancelled.");
            return;
        }
        Responses.message(response, 202, "The run stops at its next step.");
    }

    void delete(SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service)
            throws IOException, PersistenceException {
        String runId = request.getParameter("runId");
        if (RunStore.find(service, runId) == null) {
            Responses.message(response, 404, NO_RUN);
            return;
        }
        String user = request.getResourceResolver().getUserID();
        if (!RunStore.requestDelete(service, runId, user)) {
            Responses.message(response, 409, "Stop or cancel this run before deleting it.");
            return;
        }
        LOG.info("Audit run {}: deletion asked for by {}", runId, user);
        // the clean-up job does the removing, in the background; the daily run would catch it too
        if (jobManager.addJob(AuditHousekeepingJob.TOPIC, Collections.<String, Object>singletonMap("requestedBy", user)) == null) {
            LOG.warn("The clean-up could not be queued; run {} is removed by the daily clean-up", runId);
        }
        Responses.message(response, 202, "The run and its notifications are being removed.");
    }

    void resume(SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service)
            throws IOException, PersistenceException {
        if (!AuditPause.resume(service)) {
            Responses.message(response, 409, "Audits are not paused.");
            return;
        }
        LOG.info("Component Audit resumed by {}", request.getResourceResolver().getUserID());
        Responses.message(response, 202, "Audits can run again.");
    }
}
