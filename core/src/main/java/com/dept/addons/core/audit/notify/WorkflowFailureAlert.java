package com.dept.addons.core.audit.notify;

import com.adobe.granite.taskmanagement.Task;
import com.adobe.granite.taskmanagement.TaskManager;
import com.adobe.granite.taskmanagement.TaskManagerException;
import com.adobe.granite.workflow.WorkflowException;
import com.adobe.granite.workflow.WorkflowSession;
import com.adobe.granite.workflow.exec.WorkflowData;
import com.adobe.granite.workflow.model.WorkflowModel;
import com.dept.addons.core.audit.AuditPause;
import com.dept.addons.core.audit.run.FailureAlert;
import com.dept.addons.core.audit.run.Housekeeping;
import com.dept.addons.core.audit.run.RunNotifier;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tells the audit administrators about a pause: the error details are stored, and the AEM workflow
 * {@value #MODEL} is started with them as its payload; its participant step puts an item in the administrators' Inbox. When
 * the workflow cannot be started (its model has not been synced on this environment, for instance), a plain Inbox task with
 * the same details is sent instead, so the news is never lost.
 */
public final class WorkflowFailureAlert implements FailureAlert {

    public static final String MODEL = "/var/workflow/models/dept-addons-audit-failure";
    public static final String ADMINS = "dept-addons-audit-admins";

    private static final Logger LOG = LoggerFactory.getLogger(WorkflowFailureAlert.class);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm 'UTC'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter ID = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").withZone(ZoneOffset.UTC);

    @Override
    public String raise(ResourceResolver resolver, AuditPause.State pause) throws RunNotifier.NotificationException {
        String title = "Component Audit paused after " + pause.failures.size() + " failed runs";
        List<String> lines = new ArrayList<String>();
        for (AuditPause.Failure failure : pause.failures) {
            lines.add("Run " + failure.runId + " at " + WHEN.format(failure.at) + ": " + failure.message);
        }
        String details = title + ". No audit can start until an audit administrator resumes them in Tools > DEPT Addons > "
                + "Component Audit. " + String.join(" ", lines);
        String payload = store(resolver, title, details, lines, pause.since);
        try {
            return startWorkflow(resolver, payload, title, details);
        } catch (WorkflowException | RuntimeException e) {
            LOG.warn("The workflow {} could not be started; an Inbox task is sent instead. Is the model synced on this environment?",
                    MODEL, e);
            return inboxTask(resolver, title, details, payload);
        }
    }

    private static String store(ResourceResolver resolver, String title, String details, List<String> lines, Instant since)
            throws RunNotifier.NotificationException {
        Resource folder = resolver.getResource(Housekeeping.INCIDENTS);
        if (folder == null) {
            throw new RunNotifier.NotificationException("The folder " + Housekeeping.INCIDENTS + " is missing.", null);
        }
        String id = ID.format(since);
        Resource existing = folder.getChild(id);
        if (existing != null) {
            return existing.getPath();
        }
        Map<String, Object> values = new HashMap<String, Object>();
        values.put("jcr:primaryType", "nt:unstructured");
        values.put("jcr:title", title);
        values.put("details", details);
        values.put("failedRuns", lines.toArray(new String[0]));
        values.put("createdAt", Long.valueOf(System.currentTimeMillis()));
        try {
            String path = resolver.create(folder, id, values).getPath();
            resolver.commit();
            return path;
        } catch (PersistenceException e) {
            resolver.revert();
            throw new RunNotifier.NotificationException("The error details could not be stored.", e);
        }
    }

    private static String startWorkflow(ResourceResolver resolver, String payload, String title, String details)
            throws WorkflowException {
        WorkflowSession workflows = resolver.adaptTo(WorkflowSession.class);
        if (workflows == null) {
            throw new WorkflowException("Workflows are not available on this instance.");
        }
        WorkflowModel model = workflows.getModel(MODEL);
        if (model == null) {
            throw new WorkflowException("The model " + MODEL + " cannot be read: it is not synced, or access is missing.");
        }
        WorkflowData data = workflows.newWorkflowData("JCR_PATH", payload);
        data.getMetaDataMap().put("errorDetails", details);
        Map<String, Object> metadata = new HashMap<String, Object>();
        metadata.put("workflowTitle", title);
        metadata.put("startComment", details);
        return "workflow " + workflows.startWorkflow(model, data, metadata).getId();
    }

    private static String inboxTask(ResourceResolver resolver, String title, String details, String payload)
            throws RunNotifier.NotificationException {
        TaskManager tasks = resolver.adaptTo(TaskManager.class);
        if (tasks == null) {
            throw new RunNotifier.NotificationException("The Inbox is not available on this instance.", null);
        }
        try {
            Task task = tasks.getTaskManagerFactory().newTask("Notification");
            task.setName(title);
            task.setDescription(details);
            task.setCurrentAssignee(ADMINS);
            task.setContentPath(payload);
            return "inbox task " + tasks.createTask(task).getId();
        } catch (TaskManagerException e) {
            throw new RunNotifier.NotificationException("The Inbox notification could not be created.", e);
        }
    }
}
