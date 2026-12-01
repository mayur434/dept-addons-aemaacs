package com.dept.addons.core.audit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.adobe.granite.taskmanagement.Task;
import com.adobe.granite.taskmanagement.TaskManager;
import com.adobe.granite.taskmanagement.TaskManagerException;
import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.audit.ScheduleWindow;
import com.dept.addons.core.audit.notify.InboxNotifier;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import javax.jcr.Session;
import javax.jcr.nodetype.NodeTypeManager;
import javax.jcr.nodetype.NodeTypeTemplate;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Every way a run can end, and every way its jobs can arrive again, gives exactly one Inbox task, to the person who started
 * it. With the real notifier and pipeline on a real Oak repository (in memory); only the task manager is replaced.
 */
@ExtendWith(AemContextExtension.class)
class OneNotificationTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);
    private final LinkedList<AuditStage> queued = new LinkedList<AuditStage>();
    /** Who got each task. */
    private final List<String> sent = Collections.synchronizedList(new ArrayList<String>());
    private volatile boolean inboxWorks = true;
    private RuntimeException workFailure;
    private final List<ResourceResolver> opened = new ArrayList<ResourceResolver>();
    private ResourceResolver resolver;

    private final StagePipeline pipeline = new StagePipeline((stage, id) -> queued.add(stage), new InboxNotifier(),
            (r, id, stage, request, stop) -> {
                if (workFailure != null) {
                    throw workFailure;
                }
            }, (r, request) -> null, null, (r, run, request, now) -> null, Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    @SuppressWarnings("deprecation") // the tests need further sessions on the same repository
    void repository() throws Exception {
        NodeTypeManager types = context.resourceResolver().adaptTo(Session.class).getWorkspace().getNodeTypeManager();
        if (!types.hasNodeType("cq:Component")) {
            NodeTypeTemplate type = types.createNodeTypeTemplate();
            type.setName("cq:Component");
            type.setDeclaredSuperTypeNames(new String[] {"nt:unstructured"});
            types.registerNodeType(type, false);
        }
        AuditFixtures.repository(context);
        TaskManager tasks = mock(TaskManager.class, RETURNS_DEEP_STUBS);
        when(tasks.getTaskManagerFactory().newTask("Notification")).thenAnswer(call -> {
            Task task = mock(Task.class);
            when(task.getId()).thenReturn("task");
            doAnswer(set -> {
                when(task.getCurrentAssignee()).thenReturn(set.getArgument(0));
                return null;
            }).when(task).setCurrentAssignee(anyString());
            return task;
        });
        when(tasks.createTask(any(Task.class))).thenAnswer(call -> {
            if (!inboxWorks) {
                throw new TaskManagerException("no inbox");
            }
            Task task = call.getArgument(0);
            sent.add(task.getCurrentAssignee());
            return task;
        });
        context.registerAdapter(ResourceResolver.class, TaskManager.class, tasks);
        resolver = open();
    }

    @AfterEach
    void close() {
        for (ResourceResolver each : opened) {
            each.close();
        }
    }

    @SuppressWarnings("deprecation")
    private ResourceResolver open() throws Exception {
        ResourceResolver another = context.getService(ResourceResolverFactory.class).getAdministrativeResourceResolver(null);
        opened.add(another);
        return another;
    }

    private static StagePipeline.Rules rules(boolean on) {
        return new StagePipeline.Rules(on, RunCap.of(10, 24), Duration.ofHours(2), Duration.ofHours(3),
                ScheduleWindow.of("Asia/Kolkata", 0, 24));
    }

    private String newRun() throws PersistenceException {
        return RunStore.create(resolver, AuditFixtures.usage("author1"), NOW).getId();
    }

    private StagePipeline.Outcome step(ResourceResolver as, String id, AuditStage stage, boolean lastAttempt) {
        return pipeline.execute(as, id, stage, rules(true), () -> false, lastAttempt);
    }

    /** Runs the run up to, not including, its last stage. */
    private void untilFinalise(String id) {
        step(resolver, id, AuditStage.PREPARE, false);
        while (queued.getFirst() != AuditStage.FINALISE) {
            step(resolver, id, queued.removeFirst(), false);
        }
        queued.clear();
    }

    /** Every job of the run once more, the clean-up and a late close, as after restarts and repeated jobs. */
    private void everythingAgain(String id) throws Exception {
        resolver.refresh();
        for (AuditStage stage : AuditStage.values()) {
            step(resolver, id, stage, false);
            step(resolver, id, stage, true);
        }
        pipeline.abandon(resolver, id, "closed again");
        Housekeeping.run(resolver, pipeline, 10, Duration.ofDays(90), Duration.ofHours(3), NOW);
        queued.clear();
    }

    private void oneOnly(String id, RunState state) throws Exception {
        everythingAgain(id);
        assertEquals(state, RunStore.find(resolver, id).getState(), RunStore.find(resolver, id).getMessage());
        assertEquals(Collections.singletonList("author1"), sent);
        assertEquals(Collections.singletonList("task"), RunStore.find(resolver, id).getNotificationIds());
    }

    @Test
    void success() throws Exception {
        String id = newRun();
        untilFinalise(id);
        step(resolver, id, AuditStage.FINALISE, false);
        oneOnly(id, RunState.SUCCEEDED);
    }

    @Test
    void aDerivedRun() throws Exception {
        String id = RunStore.createDerived(resolver, AuditFixtures.usage("author1"), "source", NOW, NOW).getId();
        untilFinalise(id);
        step(resolver, id, AuditStage.FINALISE, false);
        oneOnly(id, RunState.SUCCEEDED);
    }

    @Test
    void failureAfterRetries() throws Exception {
        String id = newRun();
        step(resolver, id, AuditStage.PREPARE, false);
        workFailure = new IllegalStateException("broken");
        AuditStage next = queued.removeFirst();
        step(resolver, id, next, false);
        step(resolver, id, next, false);
        assertEquals(0, sent.size(), "a retry is no news");
        step(resolver, id, next, true);
        oneOnly(id, RunState.FAILED);
    }

    @Test
    void stop() throws Exception {
        String id = newRun();
        step(resolver, id, AuditStage.PREPARE, false);
        RunStore.requestStop(resolver, id, "lead");
        step(resolver, id, queued.removeFirst(), false);
        oneOnly(id, RunState.STOPPED);
    }

    @Test
    void switchedOff() throws Exception {
        String id = newRun();
        pipeline.execute(resolver, id, AuditStage.PREPARE, rules(false), () -> false, false);
        oneOnly(id, RunState.STOPPED);
    }

    @Test
    void refusal() throws Exception {
        String first = newRun();
        step(resolver, first, AuditStage.PREPARE, false);
        String second = newRun();
        step(resolver, second, AuditStage.PREPARE, false);
        oneOnly(second, RunState.REJECTED);
    }

    @Test
    void aCancelledScheduledRunWhoseJobStillFires() throws Exception {
        String id = RunStore.create(resolver, AuditFixtures.usage("author1"), NOW, NOW.plusSeconds(3600)).getId();
        RunStore.requestStop(resolver, id, "lead");
        pipeline.abandon(resolver, id, "cancelled");
        oneOnly(id, RunState.FAILED);
    }

    @Test
    void aRestartBetweenTheEndOfTheRunAndItsNotification() throws Exception {
        String id = newRun();
        // the record says finished, and nobody has been told
        AuditRun run = RunStore.find(resolver, id);
        run.finish(RunState.SUCCEEDED, "Finished.", NOW);
        resolver.commit();
        step(resolver, id, AuditStage.FINALISE, false);
        oneOnly(id, RunState.SUCCEEDED);
    }

    @Test
    void anInboxThatWorksAgainLater() throws Exception {
        inboxWorks = false;
        String id = newRun();
        untilFinalise(id);
        step(resolver, id, AuditStage.FINALISE, false);
        assertNull(RunStore.find(resolver, id).getNotificationIds());
        assertNotNull(RunStore.find(resolver, id).getNotificationProblem());
        inboxWorks = true;
        oneOnly(id, RunState.SUCCEEDED);
        assertNull(RunStore.find(resolver, id).getNotificationProblem());
    }

    @Test
    void aRecordThatCannotBeSavedAfterTheMessageWasSent() throws Exception {
        String id = newRun();
        RunStore.find(resolver, id).finish(RunState.SUCCEEDED, "Finished.", NOW);
        resolver.commit();
        ResourceResolver failing = mock(ResourceResolver.class, delegatesTo(resolver));
        final int[] saves = new int[1];
        doAnswer(call -> {
            if (++saves[0] > 1) {
                throw new PersistenceException("the repository is away");
            }
            resolver.commit();
            return null;
        }).when(failing).commit();
        step(failing, id, AuditStage.FINALISE, false);
        assertEquals(1, sent.size());
        everythingAgain(id);
        assertEquals(1, sent.size());
    }

    @Test
    void twoJobsThatBothFindTheRunUntold() throws Exception {
        String id = newRun();
        RunStore.find(resolver, id).finish(RunState.SUCCEEDED, "Finished.", NOW);
        resolver.commit();
        final ResourceResolver other = open();
        final ResourceResolver second = open();
        ResourceResolver late = mock(ResourceResolver.class, delegatesTo(second));
        doAnswer(call -> {
            // the other job tells between this one's look and its save
            step(other, id, AuditStage.FINALISE, false);
            second.commit();
            return null;
        }).when(late).commit();
        step(late, id, AuditStage.FINALISE, false);
        oneOnly(id, RunState.SUCCEEDED);
    }

    @Test
    void twoFinaliseJobsOfARunningRunOneOvertakingTheOther() throws Exception {
        String id = newRun();
        untilFinalise(id);
        final ResourceResolver other = open();
        final ResourceResolver second = open();
        ResourceResolver late = mock(ResourceResolver.class, delegatesTo(second));
        final boolean[] overtaken = new boolean[1];
        doAnswer(call -> {
            if (!overtaken[0]) {
                overtaken[0] = true;
                step(other, id, AuditStage.FINALISE, false);
            }
            second.commit();
            return null;
        }).when(late).commit();
        step(late, id, AuditStage.FINALISE, false);
        step(late, id, AuditStage.FINALISE, true);
        oneOnly(id, RunState.SUCCEEDED);
    }

    @Test
    void manyFinaliseJobsAtOnce() throws Exception {
        for (int round = 0; round < 10; round++) {
            sent.clear();
            final String id = newRun();
            untilFinalise(id);
            final CountDownLatch go = new CountDownLatch(1);
            List<Thread> threads = new ArrayList<Thread>();
            for (int i = 0; i < 4; i++) {
                final ResourceResolver own = open();
                Thread thread = new Thread(() -> {
                    try {
                        go.await();
                        step(own, id, AuditStage.FINALISE, false);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
                threads.add(thread);
                thread.start();
            }
            go.countDown();
            for (Thread thread : threads) {
                thread.join();
            }
            // what lost every collision comes back, as a failed job does
            resolver.refresh();
            step(resolver, id, AuditStage.FINALISE, false);
            assertEquals(Collections.singletonList("author1"), sent, "round " + round);
        }
    }
}
