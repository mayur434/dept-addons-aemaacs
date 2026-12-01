package com.dept.addons.core.audit.mail;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.day.cq.mailer.MessageGateway;
import com.day.cq.mailer.MessageGatewayService;
import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.settings.AuditSettings;
import com.dept.addons.core.audit.summary.BusinessSummary;
import com.dept.addons.core.audit.summary.Metric;
import io.wcm.testing.mock.aem.junit5.AemContext;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.jcr.Node;
import javax.jcr.Session;
import org.apache.commons.mail.HtmlEmail;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.ResourceResolver;

/** A finished run with its files, a mail service that records what it is given, and the email setup of an environment. */
final class MailFixtures {

    static final String EXCEL = "Component-Audit-brand-a-2026-12-01.xlsx";

    final AemContext context;
    final List<HtmlEmail> sent = new ArrayList<HtmlEmail>();
    @SuppressWarnings("unchecked")
    final MessageGateway<HtmlEmail> gateway = mock(MessageGateway.class);
    final MessageGatewayService mailService = mock(MessageGatewayService.class);

    MailFixtures(AemContext context) throws Exception {
        this.context = context;
        Session session = context.resourceResolver().adaptTo(Session.class);
        for (String path : new String[] {RunStore.ROOT, "/var/workflow/models"}) {
            Node node = session.getRootNode();
            for (String name : path.substring(1).split("/")) {
                node = node.hasNode(name) ? node.getNode(name) : node.addNode(name, "nt:unstructured");
            }
        }
        session.save();
        when(mailService.getGateway(HtmlEmail.class)).thenReturn(gateway);
        org.mockito.Mockito.doAnswer(call -> sent.add(call.getArgument(0))).when(gateway).send(org.mockito.ArgumentMatchers.any());
    }

    ResourceResolver resolver() {
        return context.resourceResolver();
    }

    void syncModel() throws Exception {
        Session session = resolver().adaptTo(Session.class);
        session.getNode("/var/workflow/models").addNode("dept-addons-audit-email", "nt:unstructured");
        session.save();
    }

    /** The email setup of an environment; the mail service is registered unless {@code withMail} is false. */
    EmailSetup setup(boolean addOnOn, boolean emailOn, boolean withMail, String... domains) {
        context.runMode("author");
        context.registerInjectActivateService(new AuditStatus(),
                Collections.<String, Object>singletonMap("enabled", String.valueOf(addOnOn)));
        if (withMail) {
            context.registerService(MessageGatewayService.class, mailService);
        }
        return context.registerInjectActivateService(new EmailSetup(), "email.enabled", emailOn, "email.allowedDomains", domains);
    }

    /** An environment where everything is set up, allowing example.com. */
    EmailSetup ready() throws Exception {
        syncModel();
        return setup(true, true, true, "example.com");
    }

    static AuditSettings emailing(String... recipients) {
        AuditSettings settings = new AuditSettings();
        settings.emailEnabled = true;
        settings.emailRecipients = new ArrayList<String>(Arrays.asList(recipients));
        return settings;
    }

    static BusinessSummary summary() {
        BusinessSummary summary = new BusinessSummary();
        summary.contentReadAt = "2026-12-01T10:00:00Z";
        summary.overallScore = 72;
        BusinessSummary.Value value = new BusinessSummary.Value();
        value.id = Metric.UNUSED_CUSTOM.getId();
        value.label = Metric.UNUSED_CUSTOM.getLabel();
        value.unit = "percent";
        value.value = 12.5;
        value.status = BusinessSummary.AMBER;
        value.action = Metric.UNUSED_CUSTOM.getAction();
        summary.metrics.add(value);
        return summary;
    }

    /** A successful run with frozen settings; no files yet. */
    String succeededRun(AuditSettings frozen) throws Exception {
        String id = RunStore.create(resolver(), AuditFixtures.usage("author1"), Instant.now()).getId();
        ModifiableValueMap record = resolver().getResource(RunStore.ROOT + "/" + id).adaptTo(ModifiableValueMap.class);
        record.put("state", "SUCCEEDED");
        record.remove("stage");
        resolver().commit();
        RunFiles.write(resolver(), id, AuditSettings.RUN_FILE, frozen);
        return id;
    }

    void file(String runId, String name, String text) throws Exception {
        RunFiles.writeBinary(resolver(), runId, name, "application/octet-stream", new ByteArrayInputStream(text.getBytes("UTF-8")));
    }

    /** A successful run with the files the report stage writes. */
    String reportedRun(AuditSettings frozen) throws Exception {
        String id = succeededRun(frozen);
        RunFiles.write(resolver(), id, BusinessSummary.FILE, summary());
        file(id, EXCEL, "report with technical detail");
        return id;
    }

    AuditRun run(String id) {
        return RunStore.find(resolver(), id);
    }
}
