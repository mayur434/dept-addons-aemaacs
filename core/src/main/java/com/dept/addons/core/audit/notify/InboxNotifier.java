package com.dept.addons.core.audit.notify;

import com.adobe.granite.taskmanagement.Task;
import com.adobe.granite.taskmanagement.TaskManager;
import com.adobe.granite.taskmanagement.TaskManagerException;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunNotifier;
import com.dept.addons.core.audit.run.RunState;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * AEM Inbox notifications through the Granite {@link TaskManager}: the person who started the run is always told; when the
 * run succeeded, the technical and business reader groups too.
 */
public final class InboxNotifier implements RunNotifier {

    public static final String TECH_GROUP = "dept-addons-audit-tech";
    public static final String BUSINESS_GROUP = "dept-addons-audit-business";
    private static final String TASK_TYPE = "Notification";
    private static final Logger LOG = LoggerFactory.getLogger(InboxNotifier.class);

    @Override
    public List<String> runFinished(ResourceResolver resolver, AuditRun run) throws NotificationException {
        TaskManager tasks = resolver.adaptTo(TaskManager.class);
        if (tasks == null) {
            throw new NotificationException("The Inbox is not available on this instance.", null);
        }
        Set<String> readers = new LinkedHashSet<String>();
        if (!run.getRequestedBy().isEmpty()) {
            readers.add(run.getRequestedBy());
        }
        if (run.getState() == RunState.SUCCEEDED) {
            readers.add(TECH_GROUP);
            readers.add(BUSINESS_GROUP);
        }
        List<String> sent = new ArrayList<String>();
        TaskManagerException failure = null;
        for (String reader : readers) {
            try {
                Task task = tasks.getTaskManagerFactory().newTask(TASK_TYPE);
                task.setName(title(run.getState()));
                task.setDescription(run.getMessage() + " Run " + run.getId() + ".");
                task.setCurrentAssignee(reader);
                sent.add(tasks.createTask(task).getId());
            } catch (TaskManagerException e) {
                LOG.warn("Audit run {}: one Inbox notification could not be created", run.getId(), e);
                failure = e;
            }
        }
        if (sent.isEmpty() && failure != null) {
            throw new NotificationException("The Inbox notification could not be created.", failure);
        }
        return sent;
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

    private static String title(RunState state) {
        switch (state) {
            case SUCCEEDED:
                return "Component Audit finished";
            case REJECTED:
                return "Component Audit not started";
            case STOPPED:
                return "Component Audit stopped";
            default:
                return "Component Audit failed";
        }
    }
}
