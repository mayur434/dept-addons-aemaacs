package com.dept.addons.core.audit.notify;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.adobe.granite.taskmanagement.Task;
import com.adobe.granite.taskmanagement.TaskManager;
import com.adobe.granite.workflow.WorkflowException;
import com.adobe.granite.workflow.WorkflowSession;
import com.adobe.granite.workflow.exec.WorkflowData;
import com.adobe.granite.workflow.model.WorkflowModel;
import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditPause;
import com.dept.addons.core.audit.run.Housekeeping;
import com.dept.addons.core.audit.run.RunNotifier;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Instant;
import java.util.Map;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

@ExtendWith(AemContextExtension.class)
class WorkflowFailureAlertTest {

    private final AemContext context = new AemContext();

    private AuditPause.State pause() throws Exception {
        AuditFixtures.repository(context);
        context.create().resource(Housekeeping.INCIDENTS);
        Instant at = Instant.parse("2026-12-01T10:00:00Z");
        AuditPause.noteFailure(context.resourceResolver(), "run-1", "The record of this run is damaged.", at);
        AuditPause.noteFailure(context.resourceResolver(), "run-2", "Took too long.", at.plusSeconds(60));
        context.resourceResolver().commit();
        return AuditPause.read(context.resourceResolver());
    }

    private Resource incident() {
        return context.resourceResolver().getResource(Housekeeping.INCIDENTS).getChildren().iterator().next();
    }

    @Test
    @SuppressWarnings("unchecked")
    void theWorkflowIsStartedWithTheErrorDetailsAsItsPayload() throws Exception {
        AuditPause.State pause = pause();
        WorkflowSession workflows = mock(WorkflowSession.class, RETURNS_DEEP_STUBS);
        WorkflowModel model = mock(WorkflowModel.class);
        WorkflowData data = mock(WorkflowData.class, RETURNS_DEEP_STUBS);
        when(workflows.getModel(WorkflowFailureAlert.MODEL)).thenReturn(model);
        when(workflows.newWorkflowData(eq("JCR_PATH"), any())).thenReturn(data);
        context.registerAdapter(ResourceResolver.class, WorkflowSession.class, workflows);

        assertTrue(new WorkflowFailureAlert().raise(context.resourceResolver(), pause).startsWith("workflow "));

        Resource stored = incident();
        String details = stored.getValueMap().get("details", String.class);
        assertTrue(details.contains("run-1") && details.contains("damaged") && details.contains("run-2") && details.contains("too long"));
        assertEquals(2, stored.getValueMap().get("failedRuns", String[].class).length);
        verify(workflows).newWorkflowData("JCR_PATH", stored.getPath());
        ArgumentCaptor<Map<String, Object>> metadata = ArgumentCaptor.forClass(Map.class);
        verify(workflows).startWorkflow(eq(model), eq(data), metadata.capture());
        assertEquals("Component Audit paused after 2 failed runs", metadata.getValue().get("workflowTitle"));
        assertEquals(details, metadata.getValue().get("startComment"));
    }

    @Test
    void withoutTheWorkflowAnInboxTaskCarriesTheSameDetails() throws Exception {
        AuditPause.State pause = pause();
        WorkflowSession workflows = mock(WorkflowSession.class);
        when(workflows.getModel(WorkflowFailureAlert.MODEL)).thenThrow(new WorkflowException("not synced"));
        context.registerAdapter(ResourceResolver.class, WorkflowSession.class, workflows);
        TaskManager tasks = mock(TaskManager.class, RETURNS_DEEP_STUBS);
        Task task = mock(Task.class);
        when(tasks.getTaskManagerFactory().newTask("Notification")).thenReturn(task);
        when(tasks.createTask(task).getId()).thenReturn("t1");
        context.registerAdapter(ResourceResolver.class, TaskManager.class, tasks);

        assertEquals("inbox task t1", new WorkflowFailureAlert().raise(context.resourceResolver(), pause));

        verify(task).setCurrentAssignee("dept-addons-audit-admins");
        verify(task).setDescription(incident().getValueMap().get("details", String.class));
        verify(task).setContentPath(incident().getPath());
    }

    @Test
    void whenNothingCanBeSentItSaysSo() throws Exception {
        AuditPause.State pause = pause();
        assertThrows(RunNotifier.NotificationException.class,
                () -> new WorkflowFailureAlert().raise(context.resourceResolver(), pause));
    }
}
