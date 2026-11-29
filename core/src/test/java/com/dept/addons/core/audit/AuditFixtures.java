package com.dept.addons.core.audit;

import io.wcm.testing.mock.aem.junit5.AemContext;
import java.util.Collections;
import org.apache.sling.api.resource.PersistenceException;

/** The repository the audit expects: what repoinit creates, and two projects with components. */
public final class AuditFixtures {

    private AuditFixtures() {
    }

    public static void repository(AemContext context) {
        context.create().resource(AuditGate.PATH);
        context.create().resource("/var/dept-addons/audit/runs");
        for (String project : new String[] {"brand-a", "brand-b"}) {
            for (String component : new String[] {"content/hero", "content/teaser"}) {
                context.create().resource("/apps/" + project + "/components/" + component,
                        Collections.<String, Object>singletonMap("jcr:primaryType", "cq:Component"));
            }
            context.create().resource("/content/" + project + "/en");
        }
        try {
            context.resourceResolver().commit();
        } catch (PersistenceException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A valid component usage request for brand-a. */
    public static AuditRequest usage(String user) {
        return AuditRequest.builder(AuditFocus.COMPONENT_USAGE, user).project("brand-a").contentRoot("/content/brand-a")
                .build(AuditLimits.DEFAULTS);
    }
}
