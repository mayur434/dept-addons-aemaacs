package com.dept.addons.core.audit.mail;

import com.dept.addons.core.audit.notify.InboxNotifier;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunNotifier;
import java.time.Instant;
import java.util.List;
import org.apache.sling.api.resource.ResourceResolver;

/** The notifications of the stage jobs: the Inbox, and after a successful run the email of its summary. */
public final class SummaryEmailNotifier implements RunNotifier {

    private final RunNotifier inbox = new InboxNotifier();
    private final EmailSetup setup;

    public SummaryEmailNotifier(EmailSetup setup) {
        this.setup = setup;
    }

    @Override
    public List<String> runFinished(ResourceResolver resolver, AuditRun run) throws NotificationException {
        return inbox.runFinished(resolver, run);
    }

    @Override
    public void runSucceeded(ResourceResolver resolver, AuditRun run) {
        EmailWorkflow.start(resolver, run, setup, Instant.now());
    }

    @Override
    public void withdraw(ResourceResolver resolver, List<String> ids) {
        inbox.withdraw(resolver, ids);
    }
}
