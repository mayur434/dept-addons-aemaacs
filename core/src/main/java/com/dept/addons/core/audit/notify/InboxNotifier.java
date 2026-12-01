package com.dept.addons.core.audit.notify;

import com.adobe.granite.taskmanagement.Task;
import com.adobe.granite.taskmanagement.TaskManager;
import com.adobe.granite.taskmanagement.TaskManagerException;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunNotifier;
import com.dept.addons.core.audit.run.RunState;
import java.util.Collections;
import java.util.List;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The AEM Inbox notification of a finished run, through the Granite {@link TaskManager}: one, to the person who started the
 * run, and to nobody else.
 */
public final class InboxNotifier implements RunNotifier {

    /** Where every notification sends its reader. */
    static final String WHERE = "Open Tools > DEPT Addons > Component Audit > Reports.";

    private static final Logger LOG = LoggerFactory.getLogger(InboxNotifier.class);

    @Override
    public List<String> runFinished(ResourceResolver resolver, AuditRun run) throws NotificationException {
        if (run.getRequestedBy().isEmpty()) {
            return Collections.emptyList();
        }
        TaskManager tasks = resolver.adaptTo(TaskManager.class);
        if (tasks == null) {
            throw new NotificationException("The Inbox is not available on this instance.", null);
        }
        try {
            Task task = tasks.getTaskManagerFactory().newTask("Notification");
            task.setName(title(run));
            task.setDescription(description(run));
            task.setCurrentAssignee(run.getRequestedBy());
            return Collections.singletonList(tasks.createTask(task).getId());
        } catch (TaskManagerException e) {
            throw new NotificationException("The Inbox notification could not be created.", e);
        }
    }

    @Override
    public void withdraw(ResourceResolver resolver, List<String> ids) {
        TaskManager tasks = resolver.adaptTo(TaskManager.class);
        if (tasks == null) {
            return;
        }
        for (String id : ids) {
            try {
                tasks.deleteTask(id);
            } catch (TaskManagerException e) {
                // already removed, for instance by the platform's task purge
                LOG.debug("Inbox task {} was not removed", id, e);
            }
        }
    }

    /** What happened and to which projects, such as "Component Audit finished: dept-a, dept-b". */
    private static String title(AuditRun run) {
        String projects = "";
        try {
            projects = ": " + String.join(", ", run.getRequest(AuditLimits.DEFAULTS).getProjects());
        } catch (IllegalArgumentException e) {
            // a damaged record still gets its news, without the names
            LOG.debug("Audit run {}: its projects cannot be read", run.getId(), e);
        }
        return "Component Audit " + outcome(run.getState()) + projects;
    }

    /** Why a run did not succeed comes from its record; then where to look. */
    private static String description(AuditRun run) {
        String why = run.getState() == RunState.SUCCEEDED ? "" : run.getMessage();
        return why.isEmpty() ? WHERE : why + " " + WHERE;
    }

    private static String outcome(RunState state) {
        switch (state) {
            case SUCCEEDED:
                return "finished";
            case REJECTED:
                return "not started";
            case STOPPED:
                return "stopped";
            default:
                return "failed";
        }
    }
}
