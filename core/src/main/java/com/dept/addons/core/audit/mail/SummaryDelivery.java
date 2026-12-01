package com.dept.addons.core.audit.mail;

import com.day.cq.mailer.MessageGateway;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.EmailRecord;
import com.dept.addons.core.audit.run.EmailState;
import com.dept.addons.core.audit.run.FrozenSettings;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.settings.AuditSettings;
import com.dept.addons.core.audit.settings.AuditSettingsValidator;
import com.dept.addons.core.audit.settings.EmailAddresses;
import com.dept.addons.core.audit.summary.BusinessSummary;
import java.io.IOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.apache.commons.mail.EmailException;
import org.apache.commons.mail.HtmlEmail;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends the summary of one run, once, after checking again everything that was checked when the email was asked for. The
 * message is made from the {@link BusinessSummary} alone and has no attachment: the report file holds technical detail and
 * never leaves AEM.
 */
final class SummaryDelivery {

    /** The longest wait for the mail server to accept a connection, so a workflow thread is never held for long. */
    static final int CONNECT_TIMEOUT_MS = 10000;
    /** The longest wait for an answer of the mail server. */
    static final int SOCKET_TIMEOUT_MS = 30000;
    private static final Logger LOG = LoggerFactory.getLogger(SummaryDelivery.class);

    /** Why an email cannot be sent, in words for people. */
    private static final class NotSendable extends Exception {
        private static final long serialVersionUID = 1L;

        NotSendable(String message) {
            super(message);
        }
    }

    /** An email ready to go. */
    private static final class Prepared {
        HtmlEmail email;
        MessageGateway<HtmlEmail> gateway;
        int recipients;
        int skipped;
    }

    private final EmailSetup setup;
    private final UnaryOperator<String> encodeForHtml;
    private final Clock clock;

    SummaryDelivery(EmailSetup setup, UnaryOperator<String> encodeForHtml, Clock clock) {
        this.setup = setup;
        this.encodeForHtml = encodeForHtml;
        this.clock = clock;
    }

    /**
     * Does nothing unless an email of this run was asked for and nobody has taken it yet. A failure is recorded on the run;
     * it is not thrown and not retried.
     */
    void deliver(ResourceResolver resolver, String runId) {
        try {
            if (!RunStore.claimEmail(resolver, runId, clock.instant())) {
                LOG.info("Audit run {}: no email is waiting to be sent", runId);
                return;
            }
        } catch (PersistenceException e) {
            LOG.warn("Audit run {}: the email could not be taken for sending: {}", runId, Failures.describe(e));
            resolver.revert();
            return;
        }
        Prepared prepared;
        try {
            prepared = prepare(resolver, runId);
        } catch (NotSendable e) {
            LOG.info("Audit run {}: the summary was not emailed: {}", runId, e.getMessage());
            fail(resolver, runId, "Not emailed: " + e.getMessage());
            return;
        } catch (IOException | EmailException | RuntimeException | LinkageError e) {
            LOG.warn("Audit run {}: the email could not be prepared: {}", runId, Failures.describe(e));
            fail(resolver, runId, "Not emailed: the message could not be prepared. See the server log.");
            return;
        }
        try {
            prepared.gateway.send(prepared.email);
        } catch (RuntimeException | LinkageError e) {
            LOG.warn("Audit run {}: the summary email was not delivered: {}", runId, Failures.describe(e));
            fail(resolver, runId, "Email not delivered: the mail server could not be reached or did not accept the message.");
            return;
        }
        String message = "Emailed to " + prepared.recipients + (prepared.recipients == 1 ? " address." : " addresses.")
                + (prepared.skipped == 0 ? "" : " Left out because their domain is not allowed: " + prepared.skipped + ".");
        LOG.info("Audit run {}: the summary was emailed to {} address(es)", runId, Integer.valueOf(prepared.recipients));
        try {
            RunStore.recordEmail(resolver, runId, EmailState.SENT, message, prepared.recipients, clock.instant());
        } catch (PersistenceException e) {
            LOG.warn("Audit run {}: the email was sent, but that could not be recorded", runId, e);
            resolver.revert();
        }
    }

    private void fail(ResourceResolver resolver, String runId, String reason) {
        resolver.revert();
        EmailRecord.failed(resolver, runId, reason, clock.instant());
    }

    private Prepared prepare(ResourceResolver resolver, String runId) throws NotSendable, IOException, EmailException {
        AuditRun run = RunStore.find(resolver, runId);
        if (run == null || run.getState() != RunState.SUCCEEDED) {
            throw new NotSendable("the run did not finish successfully.");
        }
        AuditSettings settings = FrozenSettings.read(resolver, runId);
        if (settings == null || !settings.emailEnabled) {
            throw new NotSendable("email was not allowed in the settings of this run.");
        }
        EmailSetup.Readiness readiness = setup.check(resolver);
        if (!readiness.ready) {
            throw new NotSendable(readiness.problems.get(0));
        }
        Prepared prepared = new Prepared();
        prepared.gateway = setup.gateway();
        if (prepared.gateway == null) {
            throw new NotSendable("AEM's mail service is not configured (Day CQ Mail Service).");
        }
        List<String> recipients = recipients(settings, readiness, prepared);
        BusinessSummary summary = RunFiles.read(resolver, runId, BusinessSummary.FILE, BusinessSummary.class);
        if (summary == null) {
            throw new NotSendable("the summary of this run is missing.");
        }
        List<String> projects = run.getRequest(AuditLimits.DEFAULTS).getProjects();
        HtmlEmail email = new HtmlEmail();
        email.setCharset("UTF-8");
        email.setSocketConnectionTimeout(CONNECT_TIMEOUT_MS);
        email.setSocketTimeout(SOCKET_TIMEOUT_MS);
        email.setSubject(SummaryMessage.subject(projects));
        email.setHtmlMsg(SummaryMessage.html(summary, projects, encodeForHtml));
        email.setTextMsg(SummaryMessage.text(summary, projects));
        for (String recipient : recipients) {
            email.addTo(recipient);
        }
        prepared.email = email;
        prepared.recipients = recipients.size();
        return prepared;
    }

    /** The frozen addresses that are still valid and in a domain this environment allows now, each once. */
    private static List<String> recipients(AuditSettings settings, EmailSetup.Readiness readiness, Prepared prepared)
            throws NotSendable {
        Map<String, String> allowed = new LinkedHashMap<String, String>();
        for (String recipient : settings.emailRecipients) {
            String address = recipient == null ? "" : recipient.trim();
            if (EmailAddresses.isAllowed(address, readiness.allowedDomains)
                    && allowed.size() < AuditSettingsValidator.MAX_RECIPIENTS) {
                allowed.put(address.toLowerCase(Locale.ROOT), address);
            } else {
                prepared.skipped++;
            }
        }
        if (allowed.isEmpty()) {
            throw new NotSendable("no address of this run is in an allowed email domain.");
        }
        return new ArrayList<String>(allowed.values());
    }
}
