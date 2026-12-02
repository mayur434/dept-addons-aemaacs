package com.dept.addons.core.common.platform;

/**
 * Configuration values of the form {@code $[env:NAME;default=value]}. Cloud Service replaces them with the Cloud Manager
 * variable or the default before a component sees them. A setup without that Felix plugin (a local one) hands the text
 * through as it is, so every such setting has to stay safe when it arrives unreplaced.
 */
public final class EnvironmentPlaceholders {

    private EnvironmentPlaceholders() {
    }

    /** Whether the value is a placeholder that the instance did not replace. */
    public static boolean isUnresolved(String value) {
        return value != null && value.trim().startsWith("$[");
    }
}
