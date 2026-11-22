package com.dept.addons.core.inventory.settings;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Folders under {@code /apps} that belong to the platform, to well-known products or to this add-on, never to a customer
 * project. They are not offered in the project list and the validator rejects them. The list is deliberately short: a
 * generic word such as "forms" or "reports" could be a real project name, so it is not excluded here (the project list
 * only offers folders that contain components anyway).
 */
public final class PlatformFolders {

    private static final Set<String> NAMES = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
            "cq", "wcm", "dam", "sling", "granite", "libs", "fd", "social", "commerce", "mcm", "msm", "settings", "system",
            "dept-addons", "clientlibs", "oak", "jcr", "crx", "sightly", "cloudservices", "scene7", "acs-commons",
            "aem-guides")));

    private PlatformFolders() {
    }

    public static boolean isPlatform(String name) {
        return name != null && NAMES.contains(name.toLowerCase(Locale.ROOT));
    }
}
