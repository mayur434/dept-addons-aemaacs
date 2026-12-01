package com.dept.addons.core.audit.run;

import com.dept.addons.core.audit.settings.AuditSettings;
import com.dept.addons.core.audit.settings.AuditSettingsStore;
import java.io.IOException;
import java.util.ArrayList;
import org.apache.sling.api.resource.ResourceResolver;

/** The copy of the settings a run works with, taken when it starts ({@link AuditSettings#RUN_FILE}). */
public final class FrozenSettings {

    private FrozenSettings() {
    }

    /** Copies the saved settings to the run and commits, unless the run already has its copy. */
    static void freeze(ResourceResolver resolver, String runId) throws IOException {
        if (read(resolver, runId) == null) {
            RunFiles.write(resolver, runId, AuditSettings.RUN_FILE, AuditSettingsStore.read(resolver).settings);
        }
    }

    /** The run's copy, or null when the run has none (it ended before it started). */
    public static AuditSettings read(ResourceResolver resolver, String runId) throws IOException {
        AuditSettings settings;
        try {
            settings = RunFiles.read(resolver, runId, AuditSettings.RUN_FILE, AuditSettings.class);
        } catch (RuntimeException e) {
            throw new IOException("The settings of run " + runId + " cannot be read", e);
        }
        if (settings != null) {
            // the file is repository content: a missing list must not break whoever reads it
            if (settings.emailRecipients == null) {
                settings.emailRecipients = new ArrayList<String>();
            }
        }
        return settings;
    }
}
