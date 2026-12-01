package com.dept.addons.core.audit.settings;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    // Not settings any more: never read from or saved to the repository, and to be deleted once nothing compiles against them.
    public boolean technicalReport = true;
    public boolean businessReport = true;
    public String technicalGroup = "dept-addons-audit-tech";
    public String businessGroup = "dept-addons-audit-business";
    public Map<String, Benchmark> benchmarks = new LinkedHashMap<String, Benchmark>();

    /** Unused, like the field above. */
    public static final class Benchmark {
        public Double amber;
        public Double red;
    }
}
