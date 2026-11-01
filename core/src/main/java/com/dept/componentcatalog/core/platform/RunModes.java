package com.dept.componentcatalog.core.platform;

import org.apache.sling.settings.SlingSettingsService;

/**
 * Run-mode checks. The audit and the report job are Author-only: on Publish nothing is registered (the OSGi
 * components need a configuration that only exists under {@code config.author}), and this is the second guard for
 * code paths that can still be reached.
 */
public final class RunModes {

    public static final String AUTHOR = "author";
    public static final String PUBLISH = "publish";

    private RunModes() {
    }

    public static boolean isAuthor(SlingSettingsService settings) {
        return settings != null && settings.getRunModes().contains(AUTHOR);
    }
}
