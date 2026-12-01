package com.dept.addons.core.audit.mail;

import com.adobe.granite.workflow.PayloadMap;
import com.adobe.granite.workflow.WorkflowException;
import com.adobe.granite.workflow.WorkflowSession;
import com.adobe.granite.workflow.exec.WorkItem;
import com.adobe.granite.workflow.exec.WorkflowProcess;
import com.adobe.granite.workflow.metadata.MetaDataMap;
import com.dept.addons.core.audit.AuditServiceAccess;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.run.RunStore;
import java.time.Clock;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;
import org.apache.sling.xss.XSSAPI;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The one step of the workflow {@code dept-addons-audit-email}: emails the summary of the run in the payload. It
 * never throws, so the workflow is never retried (no email twice) and leaves no failed instance behind, and it never uses
 * the workflow session to change anything: the outcome goes on the run record through the audit's own service user.
 */
@Component(service = WorkflowProcess.class, configurationPolicy = ConfigurationPolicy.REQUIRE,
        property = {"process.label=" + EmailBusinessSummaryProcess.LABEL})
public class EmailBusinessSummaryProcess implements WorkflowProcess {

    public static final String LABEL = "DEPT Addons: Email Component Audit summary";

    private static final Pattern RUN = Pattern.compile(Pattern.quote(RunStore.ROOT + "/") + "([A-Za-z0-9_-]{1,64})");
    private static final Logger LOG = LoggerFactory.getLogger(EmailBusinessSummaryProcess.class);

    @Reference
    private ResourceResolverFactory resolverFactory;

    @Reference
    private AuditStatus status;

    @Reference
    private EmailSetup setup;

    @Reference
    private XSSAPI xss;

    @Override
    public void execute(WorkItem item, WorkflowSession session, MetaDataMap args) throws WorkflowException {
        try {
            if (!status.isEnabled()) {
                LOG.info("Component Audit is switched off; nothing is emailed");
                return;
            }
            String runId = runId(item);
            if (runId == null) {
                LOG.warn("The audit email workflow was started without an audit run as its payload; nothing is emailed");
                return;
            }
            try (ResourceResolver resolver = AuditServiceAccess.open(resolverFactory)) {
                new SummaryDelivery(setup, new UnaryOperator<String>() {
                    @Override
                    public String apply(String text) {
                        return xss.encodeForHTML(text);
                    }
                }, Clock.systemUTC()).deliver(resolver, runId);
            }
        } catch (Exception | LinkageError e) {
            LOG.error("The audit email step failed: {}", Failures.describe(e));
        }
    }

    private static String runId(WorkItem item) {
        if (!PayloadMap.TYPE_JCR_PATH.equals(item.getWorkflowData().getPayloadType())) {
            return null;
        }
        Matcher m = RUN.matcher(String.valueOf(item.getWorkflowData().getPayload()));
        return m.matches() ? m.group(1) : null;
    }
}
