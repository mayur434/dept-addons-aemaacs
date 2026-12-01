package com.dept.addons.core.audit.mail;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adobe.granite.workflow.WorkflowException;
import com.adobe.granite.workflow.WorkflowSession;
import com.adobe.granite.workflow.exec.WorkItem;
import com.adobe.granite.workflow.exec.WorkflowData;
import com.adobe.granite.workflow.model.WorkflowModel;
import com.dept.addons.core.audit.run.EmailState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.settings.AuditSettings;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Instant;
import java.util.Map;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.apache.sling.xss.XSSAPI;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

/** Starting the email workflow after a run, and the workflow step itself. */
@ExtendWith(AemContextExtension.class)
class EmailStartTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);
    private final WorkflowSession workflows = mock(WorkflowSession.class);
    private final WorkflowData data = mock(WorkflowData.class);
    private MailFixtures mail;

    @BeforeEach
    void repository() throws Exception {
        mail = new MailFixtures(context);
        context.registerAdapter(ResourceResolver.class, WorkflowSession.class, workflows);
        WorkflowModel model = mock(WorkflowModel.class);
        when(workflows.getModel(EmailWorkflow.MODEL)).thenReturn(model);
        when(workflows.newWorkflowData(eq("JCR_PATH"), any())).thenReturn(data);
    }

    private void start(EmailSetup setup, String id) {
        EmailWorkflow.start(mail.resolver(), mail.run(id), setup, Instant.now());
    }

    @Test
    @SuppressWarnings("unchecked")
    void theWorkflowIsStartedWithTheRunFolderAndATitle() throws Exception {
        EmailSetup setup = mail.ready();
        String id = mail.reportedRun(MailFixtures.emailing("a@example.com"));
        start(setup, id);
        verify(workflows).newWorkflowData("JCR_PATH", RunStore.ROOT + "/" + id);
        ArgumentCaptor<Map<String, Object>> metadata = ArgumentCaptor.forClass(Map.class);
        verify(workflows).startWorkflow(any(WorkflowModel.class), eq(data), metadata.capture());
        assertEquals("Component Audit email: brand-a " + id, metadata.getValue().get("workflowTitle"));
        assertEquals(EmailState.REQUESTED, mail.run(id).getEmailState());
        // a repeated finalise starts nothing more
        start(setup, id);
        verify(workflows).startWorkflow(any(WorkflowModel.class), eq(data), anyMap());
    }

    @Test
    void aRunWhoseSettingsDoNotAskForEmailStartsNothing() throws Exception {
        EmailSetup setup = mail.ready();
        AuditSettings off = MailFixtures.emailing("a@example.com");
        off.emailEnabled = false;
        String id = mail.reportedRun(off);
        start(setup, id);
        assertNull(mail.run(id).getEmailState());
        verifyNoInteractions(workflows);
    }

    @Test
    void whereEmailIsNotSetUpNothingStartsAndTheRunSaysWhy() throws Exception {
        EmailSetup setup = mail.setup(true, true, true, "example.com");
        String id = mail.reportedRun(MailFixtures.emailing("a@example.com"));
        start(setup, id);
        verifyNoInteractions(workflows);
        assertEquals(EmailState.FAILED, mail.run(id).getEmailState());
        assertTrue(mail.run(id).getEmailMessage().contains("not synced"), mail.run(id).getEmailMessage());
    }

    @Test
    void aWorkflowThatCannotBeStartedIsRecordedAndReported() throws Exception {
        EmailSetup setup = mail.ready();
        when(workflows.startWorkflow(any(), any(), anyMap())).thenThrow(new WorkflowException("denied"));
        String id = mail.reportedRun(MailFixtures.emailing("a@example.com"));
        assertDoesNotThrow(() -> start(setup, id));
        assertEquals(EmailState.FAILED, mail.run(id).getEmailState());
        assertEquals("Not emailed: the email workflow could not be started.", mail.run(id).getEmailMessage());
    }

    private EmailBusinessSummaryProcess step() {
        XSSAPI xss = mock(XSSAPI.class);
        when(xss.encodeForHTML(any())).thenAnswer(call -> call.getArgument(0));
        context.registerService(XSSAPI.class, xss);
        return context.registerInjectActivateService(new EmailBusinessSummaryProcess());
    }

    private static WorkItem item(String type, Object payload) {
        WorkItem item = mock(WorkItem.class);
        WorkflowData payloadData = mock(WorkflowData.class);
        when(item.getWorkflowData()).thenReturn(payloadData);
        when(payloadData.getPayloadType()).thenReturn(type);
        when(payloadData.getPayload()).thenReturn(payload);
        return item;
    }

    private String requested() throws Exception {
        String id = mail.reportedRun(MailFixtures.emailing("a@example.com"));
        RunStore.recordEmail(mail.resolver(), id, EmailState.REQUESTED, "Waiting.", 0, Instant.now());
        return id;
    }

    @Test
    void theStepSendsTheEmailOfTheRunInItsPayloadWithoutTheWorkflowSession() throws Exception {
        mail.ready();
        String id = requested();
        WorkflowSession engine = mock(WorkflowSession.class);
        step().execute(item("JCR_PATH", RunStore.ROOT + "/" + id), engine, null);
        assertEquals(1, mail.sent.size());
        assertEquals(EmailState.SENT, RunStore.find(mail.resolver(), id).getEmailState());
        verifyNoInteractions(engine);
    }

    @Test
    void theStepIgnoresAnyOtherPayload() throws Exception {
        mail.ready();
        String id = requested();
        EmailBusinessSummaryProcess step = step();
        for (WorkItem other : new WorkItem[] {item("JCR_PATH", "/content/brand-a"), item("JCR_PATH", RunStore.ROOT + "/" + id + "/x"),
            item("JCR_PATH", RunStore.ROOT + "/.."), item("BINARY", RunStore.ROOT + "/" + id), item("JCR_PATH", null)}) {
            step.execute(other, null, null);
        }
        assertTrue(mail.sent.isEmpty());
    }

    @Test
    void switchedOffTheStepDoesNothing() throws Exception {
        mail.syncModel();
        mail.setup(false, true, true, "example.com");
        String id = requested();
        step().execute(item("JCR_PATH", RunStore.ROOT + "/" + id), null, null);
        assertTrue(mail.sent.isEmpty());
        assertEquals(EmailState.REQUESTED, mail.run(id).getEmailState());
    }

    @Test
    void theStepNeverThrows() throws Exception {
        mail.ready();
        WorkItem broken = mock(WorkItem.class);
        when(broken.getWorkflowData()).thenThrow(new IllegalStateException("a@example.com"));
        EmailBusinessSummaryProcess step = step();
        assertDoesNotThrow(() -> step.execute(broken, null, null));
    }
}
