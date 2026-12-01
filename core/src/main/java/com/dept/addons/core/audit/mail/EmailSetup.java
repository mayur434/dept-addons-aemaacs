package com.dept.addons.core.audit.mail;

import com.day.cq.mailer.MessageGateway;
import com.day.cq.mailer.MessageGatewayService;
import com.dept.addons.core.audit.AuditServiceAccess;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.settings.EmailAddresses;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.apache.commons.mail.HtmlEmail;
import org.apache.sling.api.resource.LoginException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Whether this environment can email the summary of a run, and why not. It does no work of its own: the console asks it before
 * offering email, the pipeline before starting the email workflow, and the workflow step before sending.
 */
@Component(service = EmailSetup.class, configurationPolicy = ConfigurationPolicy.REQUIRE)
@Designate(ocd = EmailSetup.Config.class)
public class EmailSetup {

    private static final Logger LOG = LoggerFactory.getLogger(EmailSetup.class);

    @ObjectClassDefinition(name = "DEPT Addons - Component Audit email",
            description = "Whether the audit may email the summary of a run on this environment, and to which domains.")
    public @interface Config {
        @AttributeDefinition(name = "Email enabled", description = "Switch for this environment. The mail service (Day CQ Mail "
                + "Service) and the synced workflow model are needed too.")
        boolean email_enabled() default false;

        @AttributeDefinition(name = "Allowed domains", description = "Email goes only to addresses in these domains, such as "
                + "example.com. Subdomains are listed themselves. Empty: nothing can be sent.")
        String[] email_allowedDomains() default {};
    }

    /** The answer for the console. */
    public static final class Readiness {
        public final boolean ready;
        /** Why not, in words for people, the first thing to do first; empty when ready. */
        public final List<String> problems;
        /** In lower case. */
        public final Set<String> allowedDomains;

        private Readiness(List<String> problems, Set<String> allowedDomains) {
            this.ready = problems.isEmpty();
            this.problems = Collections.unmodifiableList(problems);
            this.allowedDomains = allowedDomains;
        }
    }

    @Reference
    private ResourceResolverFactory resolverFactory;

    @Reference
    private AuditStatus status;

    /** AEM's mail service; optional, so the add-on also works where there is none. */
    @Reference(cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC,
            policyOption = ReferencePolicyOption.GREEDY)
    private volatile MessageGatewayService mailService;

    private volatile boolean switchedOn;
    private volatile Set<String> allowedDomains = Collections.emptySet();

    @Activate
    @Modified
    void activate(Config config) {
        switchedOn = config.email_enabled();
        allowedDomains = Collections.unmodifiableSet(EmailAddresses.domains(config.email_allowedDomains()));
    }

    /** The domains this environment may send to, for the settings validator; empty means none. */
    public Set<String> allowedDomains() {
        return allowedDomains;
    }

    /** Checks everything, as the audit service user. */
    public Readiness check() {
        try (ResourceResolver service = AuditServiceAccess.open(resolverFactory)) {
            return check(service);
        } catch (LoginException e) {
            LOG.error("The audit service user cannot log in; check the repoinit and service user mapping of the audit", e);
            return new Readiness(Collections.singletonList("The audit's service user cannot log in. Ask an administrator to check "
                    + "the server log."), allowedDomains);
        }
    }

    /** @param service the audit service resolver, which may read the workflow models */
    Readiness check(ResourceResolver service) {
        List<String> problems = new ArrayList<String>();
        if (!status.isEnabled()) {
            problems.add("Component Audit is switched off on this environment.");
        }
        if (!switchedOn) {
            problems.add("Email is switched off for this environment (OSGi setting email.enabled).");
        }
        Set<String> domains = allowedDomains;
        if (domains.isEmpty()) {
            problems.add("No email domain is allowed on this environment (OSGi setting email.allowedDomains).");
        }
        if (gateway() == null) {
            problems.add("AEM's mail service is not configured (Day CQ Mail Service).");
        }
        if (service.getResource(EmailWorkflow.MODEL) == null) {
            problems.add("The email workflow is not synced: in Tools > Workflow > Models, edit \"DEPT Addons - Component Audit "
                    + "email\" and press Sync.");
        }
        return new Readiness(problems, domains);
    }

    /** What sends an HTML email, or null when this instance cannot. */
    MessageGateway<HtmlEmail> gateway() {
        MessageGatewayService service = mailService;
        return service == null ? null : service.getGateway(HtmlEmail.class);
    }
}
