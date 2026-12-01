package com.dept.addons.core.audit.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.adobe.granite.taskmanagement.Task;
import com.adobe.granite.taskmanagement.TaskManager;
import com.adobe.granite.workflow.WorkflowSession;
import com.adobe.granite.workflow.exec.WorkflowData;
import com.adobe.granite.workflow.model.WorkflowModel;
import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.audit.ScheduleWindow;
import com.dept.addons.core.audit.run.EmailState;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StagePipeline;
import com.dept.addons.core.audit.settings.AuditSettingsStore;
import com.dept.addons.core.audit.summary.BusinessSummary;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedList;
import javax.jcr.Node;
import javax.jcr.Session;
import javax.jcr.nodetype.NodeTypeManager;
import javax.jcr.nodetype.NodeTypeTemplate;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * A whole run on a real repository (in memory), with the notifier the stage jobs use: settings saved in the console, frozen
 * at prepare, one Inbox notification, and the email workflow started when the run has succeeded.
 */
@ExtendWith(AemContextExtension.class)
class EmailEndToEndTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);

    /** The component node type, where the in-memory repository does not know it yet. */
    private static void componentType(Session session) throws Exception {
        NodeTypeManager types = session.getWorkspace().getNodeTypeManager();
        if (!types.hasNodeType("cq:Component")) {
            NodeTypeTemplate type = types.createNodeTypeTemplate();
            type.setName("cq:Component");
            type.setDeclaredSuperTypeNames(new String[] {"nt:hierarchyNode"});
            types.registerNodeType(type, false);
        }
    }

    @Test
    void aSuccessfulRunSendsOneNotificationAndAFailedEmailNoSecondOne() throws Exception {
        MailFixtures mail = new MailFixtures(context);
        ResourceResolver resolver = mail.resolver();
        Session session = resolver.adaptTo(Session.class);
        componentType(session);
        for (String path : new String[] {AuditGate.PATH, "/apps/brand-a/components/content"}) {
            Node node = session.getRootNode();
            for (String name : path.substring(1).split("/")) {
                node = node.hasNode(name) ? node.getNode(name) : node.addNode(name, "nt:unstructured");
            }
        }
        session.getNode("/apps/brand-a/components/content").addNode("hero", "cq:Component");
        session.save();

        com.dept.addons.core.audit.settings.AuditSettings settings = MailFixtures.emailing("a@example.com");
        AuditSettingsStore.save(resolver, settings, 0, Collections.singleton("example.com"));

        TaskManager tasks = mock(TaskManager.class, RETURNS_DEEP_STUBS);
        Task task = mock(Task.class);
        when(task.getId()).thenReturn("t");
        when(tasks.getTaskManagerFactory().newTask("Notification")).thenReturn(task);
        when(tasks.createTask(any(Task.class))).thenReturn(task);
        context.registerAdapter(ResourceResolver.class, TaskManager.class, tasks);
        WorkflowSession workflows = mock(WorkflowSession.class);
        context.registerAdapter(ResourceResolver.class, WorkflowSession.class, workflows);
        when(workflows.getModel(EmailWorkflow.MODEL)).thenReturn(mock(WorkflowModel.class));
        WorkflowData data = mock(WorkflowData.class);
        when(workflows.newWorkflowData(eq("JCR_PATH"), any())).thenReturn(data);

        EmailSetup setup = mail.ready();
        LinkedList<AuditStage> queued = new LinkedList<AuditStage>();
        StagePipeline pipeline = new StagePipeline((stage, id) -> queued.add(stage), new SummaryEmailNotifier(setup),
                (r, id, stage, request, stop) -> {
                    if (stage == AuditStage.REPORT) {
                        RunFiles.write(r, id, BusinessSummary.FILE, MailFixtures.summary());
                    }
                }, (r, request) -> null, null, Clock.systemUTC());
        StagePipeline.Rules rules = new StagePipeline.Rules(true, RunCap.of(5, 24), Duration.ofHours(2), Duration.ofHours(3),
                ScheduleWindow.of("Asia/Kolkata", 0, 24));
        AuditRequest request = AuditRequest.builder(AuditFocus.CODE_HEALTH, "author1").project("brand-a").build(AuditLimits.DEFAULTS);
        String id = RunStore.create(resolver, request, Instant.now()).getId();
        pipeline.execute(resolver, id, AuditStage.PREPARE, rules, () -> false, false);
        while (!queued.isEmpty()) {
            pipeline.execute(resolver, id, queued.removeFirst(), rules, () -> false, false);
        }

        assertEquals(RunState.SUCCEEDED, RunStore.find(resolver, id).getState(), RunStore.find(resolver, id).getMessage());
        assertEquals(Collections.singletonList("t"), RunStore.find(resolver, id).getNotificationIds());
        assertEquals(EmailState.REQUESTED, RunStore.find(resolver, id).getEmailState(), RunStore.find(resolver, id).getEmailMessage());
        verify(workflows).startWorkflow(any(WorkflowModel.class), eq(data), org.mockito.ArgumentMatchers.anyMap());

        // the mail server refuses, and the last job of the run arrives again
        org.mockito.Mockito.doThrow(new IllegalStateException("refused")).when(mail.gateway).send(any());
        new SummaryDelivery(setup, text -> text, Clock.systemUTC()).deliver(resolver, id);
        pipeline.execute(resolver, id, AuditStage.FINALISE, rules, () -> false, false);
        assertEquals(EmailState.FAILED, RunStore.find(resolver, id).getEmailState());
        verify(tasks, org.mockito.Mockito.times(1)).createTask(any(Task.class));
    }
}
