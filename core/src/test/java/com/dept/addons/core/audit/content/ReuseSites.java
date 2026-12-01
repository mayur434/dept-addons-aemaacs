package com.dept.addons.core.audit.content;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditRequest;

/** The content tests' sample project, for the tests of reuse. */
public final class ReuseSites {

    private ReuseSites() {
    }

    public static void sample(ContentFixtures repository) {
        SampleSite.build(repository);
    }

    /** Complete content usage with Experience Fragments. */
    public static AuditRequest.Builder complete() {
        return SampleSite.complete();
    }

    public static AuditRequest.Builder focus(AuditFocus focus) {
        return SampleSite.focus(focus);
    }
}
