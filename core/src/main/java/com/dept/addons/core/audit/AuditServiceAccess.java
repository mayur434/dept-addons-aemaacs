package com.dept.addons.core.audit;

import java.util.Collections;
import org.apache.sling.api.resource.LoginException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;

/** The audit's service user: it reads components, configuration and content, and writes only the audit's own data. */
public final class AuditServiceAccess {

    private static final String SUBSERVICE = "audit";

    private AuditServiceAccess() {
    }

    /** The caller closes the resolver. */
    public static ResourceResolver open(ResourceResolverFactory factory) throws LoginException {
        return factory.getServiceResourceResolver(
                Collections.<String, Object>singletonMap(ResourceResolverFactory.SUBSERVICE, SUBSERVICE));
    }
}
