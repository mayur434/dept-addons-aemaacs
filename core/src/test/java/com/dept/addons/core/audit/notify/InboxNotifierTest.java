package com.dept.addons.core.audit.notify;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.adobe.granite.taskmanagement.Task;
import com.adobe.granite.taskmanagement.TaskManager;
import com.adobe.granite.taskmanagement.TaskManagerException;
import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunNotifier;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.apache.sling.api.resource.ResourceResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

@ExtendWith(AemContextExtension.class)
class InboxNotifierTest {

    private final AemContext context = new AemContext();
    private final List<Task> created = new ArrayList<Task>();

    private AuditRun run(RunState state) {
        AuditRun run = mock(AuditRun.class);
        when(run.getId()).thenReturn("r1");
        when(run.getState()).thenReturn(state);
        when(run.getRequestedBy()).thenReturn("author1");
        when(run.getMessage()).thenReturn("Done.");
        return run;
    }

    private TaskManager inbox() throws TaskManagerException {
        TaskManager tasks = mock(TaskManager.class, RETURNS_DEEP_STUBS);
        when(tasks.getTaskManagerFactory().newTask("Notification")).thenAnswer(call -> {
            Task task = mock(Task.class);
            when(task.getId()).thenReturn("id" + created.size());
            created.add(task);
            return task;
        });
        when(tasks.createTask(any(Task.class))).thenAnswer(call -> call.getArgument(0));
        context.registerAdapter(ResourceResolver.class, TaskManager.class, tasks);
        return tasks;
    }

    private List<String> assignees() {
        List<String> out = new ArrayList<String>();
        for (Task task : created) {
            ArgumentCaptor<String> who = ArgumentCaptor.forClass(String.class);
            verify(task).setCurrentAssignee(who.capture());
            out.add(who.getValue());
        }
        return out;
    }

    @Test
    void aSuccessfulRunTellsTheRequesterAndBothReaderGroups() throws Exception {
        inbox();
        List<String> ids = new InboxNotifier().runFinished(context.resourceResolver(), run(RunState.SUCCEEDED));
        assertEquals(3, ids.size());
        assertEquals(java.util.Arrays.asList("author1", "dept-addons-audit-tech", "dept-addons-audit-business"), assignees());
    }

    @Test
    void anythingElseTellsTheRequesterOnly() throws Exception {
        TaskManager tasks = inbox();
        new InboxNotifier().runFinished(context.resourceResolver(), run(RunState.REJECTED));
        verify(tasks, times(1)).createTask(any(Task.class));
        verify(created.get(0)).setName("Component Audit not started");
    }

    @Test
    void whenNothingCanBeSentItSaysSo() throws Exception {
        TaskManager tasks = inbox();
        when(tasks.createTask(any(Task.class))).thenThrow(new TaskManagerException("no"));
        assertThrows(RunNotifier.NotificationException.class,
                () -> new InboxNotifier().runFinished(context.resourceResolver(), run(RunState.FAILED)));
    }

    @Test
    void withoutAnInboxItSaysSo() {
        AuditFixtures.repository(context);
        assertThrows(RunNotifier.NotificationException.class,
                () -> new InboxNotifier().runFinished(context.resourceResolver(), run(RunState.FAILED)));
    }
}
