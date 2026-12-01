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
import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunNotifier;
import com.dept.addons.core.audit.run.RunState;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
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
        AuditRequest request = request("dept-a", "dept-b");
        when(run.getRequest(any())).thenReturn(request);
        return run;
    }

    private static AuditRequest request(String... projects) {
        AuditRequest.Builder builder = AuditRequest.builder(AuditFocus.CODE_HEALTH, "author1");
        for (String project : projects) {
            builder.project(project);
        }
        return builder.build(AuditLimits.DEFAULTS);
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
    void aSuccessfulRunTellsItsRequesterOnlyAndSaysWhereToLook() throws Exception {
        TaskManager tasks = inbox();
        List<String> ids = new InboxNotifier().runFinished(context.resourceResolver(), run(RunState.SUCCEEDED));
        assertEquals(java.util.Arrays.asList("id0"), ids);
        assertEquals(java.util.Arrays.asList("author1"), assignees());
        verify(tasks, times(1)).createTask(any(Task.class));
        verify(created.get(0)).setName("Component Audit finished: dept-a, dept-b");
        verify(created.get(0)).setDescription("Open Tools > DEPT Addons > Component Audit > Reports.");
    }

    @Test
    void anythingElseSaysWhatHappenedAndWhy() throws Exception {
        TaskManager tasks = inbox();
        RunState[] states = {RunState.REJECTED, RunState.STOPPED, RunState.FAILED};
        String[] words = {"not started", "stopped", "failed"};
        for (int i = 0; i < states.length; i++) {
            new InboxNotifier().runFinished(context.resourceResolver(), run(states[i]));
            verify(created.get(i)).setName("Component Audit " + words[i] + ": dept-a, dept-b");
            verify(created.get(i)).setDescription("Done. Open Tools > DEPT Addons > Component Audit > Reports.");
        }
        verify(tasks, times(3)).createTask(any(Task.class));
        assertEquals(java.util.Arrays.asList("author1", "author1", "author1"), assignees());
    }

    @Test
    void aDamagedRecordStillGetsItsNews() throws Exception {
        inbox();
        AuditRun damaged = run(RunState.FAILED);
        when(damaged.getRequest(any())).thenThrow(new IllegalArgumentException("no projects"));
        new InboxNotifier().runFinished(context.resourceResolver(), damaged);
        verify(created.get(0)).setName("Component Audit failed");
    }

    @Test
    void aRunNobodyStartedTellsNobody() throws Exception {
        TaskManager tasks = inbox();
        AuditRun run = run(RunState.SUCCEEDED);
        when(run.getRequestedBy()).thenReturn("");
        assertEquals(java.util.Collections.emptyList(), new InboxNotifier().runFinished(context.resourceResolver(), run));
        verify(tasks, times(0)).createTask(any(Task.class));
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
