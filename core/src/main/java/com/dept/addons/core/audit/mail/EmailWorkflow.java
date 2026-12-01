package com.dept.addons.core.audit.mail;

import com.adobe.granite.workflow.PayloadMap;
import com.adobe.granite.workflow.WorkflowException;
import com.adobe.granite.workflow.WorkflowSession;
import com.adobe.granite.workflow.exec.WorkflowData;
import com.adobe.granite.workflow.model.WorkflowModel;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.EmailRecord;
import com.dept.addons.core.audit.run.FrozenSettings;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.settings.AuditSettings;
import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Starts the workflow {@value #MODEL} for a successful run whose frozen settings ask for an email, when this environment can
 * send one. The run folder is the payload.
 */
final class EmailWorkflow {

    static final String MODEL = "/var/workflow/models/dept-addons-audit-email";

    private static final Logger LOG = LoggerFactory.getLogger(EmailWorkflow.class);

    private EmailWorkflow() {
    }

    /** Never throws: when the email cannot be started, the run says why. */
    static void start(ResourceResolver resolver, AuditRun run, EmailSetup setup, Instant now) {
        String runId = run.getId();
        try {
            AuditSettings settings = FrozenSettings.read(resolver, runId);
            if (settings == null || !settings.emailEnabled) {
                return;
            }
            EmailSetup.Readiness readiness = setup.check(resolver);
            if (!readiness.ready) {
                EmailRecord.failed(resolver, runId, "Not emailed: " + readiness.problems.get(0), now);
                return;
            }
            // saved before the start, so that the step finds the request however fast it runs
            if (!RunStore.requestEmail(resolver, runId, now)) {
                return;
            }
        } catch (PersistenceException e) {
            // another caller saved first, or a later call finds the run still without an email state
            LOG.warn("Audit run {}: the email request could not be saved: {}", runId, Failures.describe(e));
            resolver.revert();
            return;
        } catch (IOException | RuntimeException e) {
            notStarted(resolver, runId, e, now);
            return;
        }
        try {
            startWorkflow(resolver, runId, title(run));
            LOG.info("Audit run {}: the email workflow was started", runId);
        } catch (WorkflowException | RuntimeException e) {
            notStarted(resolver, runId, e, now);
        }
    }

    private static void notStarted(ResourceResolver resolver, String runId, Exception e, Instant now) {
        LOG.warn("Audit run {}: the email workflow could not be started: {}", runId, Failures.describe(e));
        resolver.revert();
        EmailRecord.failed(resolver, runId, "Not emailed: the email workflow could not be started.", now);
    }

    private static String title(AuditRun run) {
        String projects = String.join(", ", run.getRequest(AuditLimits.DEFAULTS).getProjects());
        return "Component Audit email: " + projects + " " + run.getId();
    }

    private static void startWorkflow(ResourceResolver resolver, String runId, String title) throws WorkflowException {
        WorkflowSession workflows = resolver.adaptTo(WorkflowSession.class);
        if (workflows == null) {
            throw new WorkflowException("Workflows are not available on this instance.");
        }
        WorkflowModel model = workflows.getModel(MODEL);
        if (model == null) {
            throw new WorkflowException("The model " + MODEL + " cannot be read: it is not synced, or access is missing.");
        }
        WorkflowData data = workflows.newWorkflowData(PayloadMap.TYPE_JCR_PATH, RunStore.ROOT + "/" + runId);
        Map<String, Object> metadata = new HashMap<String, Object>();
        metadata.put("workflowTitle", title);
        workflows.startWorkflow(model, data, metadata);
    }
}
