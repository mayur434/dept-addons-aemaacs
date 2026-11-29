package com.dept.addons.core.audit.run;

import com.dept.addons.core.audit.AuditRequest;
import org.apache.sling.api.resource.ResourceResolver;

/** What the prepare stage asks about the content before a run is allowed to read it. */
public interface ContentCheck {

    /** Why the run must not start, in words for people; null when it may. */
    String problem(ResourceResolver resolver, AuditRequest request) throws Exception;
}
