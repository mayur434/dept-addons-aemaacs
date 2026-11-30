package com.dept.addons.core.audit.run;

import com.dept.addons.core.audit.AuditPause;
import org.apache.sling.api.resource.ResourceResolver;

/** Tells the audit administrators that audits are paused, with the details of the failures. */
public interface FailureAlert {

    /** Returns a reference to what was sent. */
    String raise(ResourceResolver resolver, AuditPause.State pause) throws RunNotifier.NotificationException;
}
