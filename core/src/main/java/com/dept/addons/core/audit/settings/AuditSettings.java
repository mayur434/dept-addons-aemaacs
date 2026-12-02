package com.dept.addons.core.audit.settings;

import java.util.ArrayList;
import java.util.List;

/**
 * What an audit administrator sets in the console. A run freezes a copy ({@link #RUN_FILE}) when it starts, so a change
 * never alters a run that is under way.
 */
public final class AuditSettings {

    /** The frozen copy below the run record. */
    public static final String RUN_FILE = "settings.json.gz";

    public int keepRuns = 10;
    public int keepDays = 90;
    public boolean emailEnabled;
    public List<String> emailRecipients = new ArrayList<String>();
}
