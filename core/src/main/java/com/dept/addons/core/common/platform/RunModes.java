package com.dept.addons.core.common.platform;

import org.apache.sling.settings.SlingSettingsService;

/**
 * Run-mode checks. DEPT Addons consoles and jobs are Author-only: on Publish nothing is registered (the OSGi
 * components need a configuration that only exists under {@code config.author}), and this is the second guard for
 * code paths that can still be reached.
 */
public final class RunModes {

    public static final String AUTHOR = "author";
    public static final String PUBLISH = "publish";
    /** The run mode of a production environment: set by Cloud Service itself, by the operator elsewhere. */
    public static final String PRODUCTION = "prod";

    private RunModes() {
    }

    public static boolean isAuthor(SlingSettingsService settings) {
        return settings != null && settings.getRunModes().contains(AUTHOR);
    }

    /** True on production, and also when the run modes cannot be read: callers use this to hold something back. */
    public static boolean isProduction(SlingSettingsService settings) {
        return settings == null || settings.getRunModes().contains(PRODUCTION);
    }
}
