package com.dept.addons.core.audit.run;

import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

/**
 * The version of the add-on that is running. Data read by one version is not read from by another, because what is read and
 * how it is stored may differ.
 */
public final class AddonVersion {

    /** Outside OSGi, as in unit tests, there is no bundle to ask. */
    private static final String OUTSIDE_A_BUNDLE = "unbundled";

    private AddonVersion() {
    }

    public static String current() {
        Bundle bundle = FrameworkUtil.getBundle(AddonVersion.class);
        return bundle == null ? OUTSIDE_A_BUNDLE : bundle.getVersion().toString();
    }
}
