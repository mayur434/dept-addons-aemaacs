package com.dept.addons.core.inventory.refresh;

import java.util.ArrayList;
import java.util.List;

/**
 * The outcome of one run as the console shows it, stored as one JSON text (Gson) under {@code /var/dept-addons}. A plain
 * object with public fields on purpose: Gson reads and writes it, nothing else is needed.
 */
public final class RunRecord {

    public static final String SUCCEEDED = "SUCCEEDED";
    public static final String KEPT_PREVIOUS = "KEPT_PREVIOUS";
    public static final String FAILED = "FAILED";
    public static final String CANCELLED = "CANCELLED";
    public static final String ACTIVE = "ACTIVE";

    /** Per-project result. */
    public static final class Project {
        public String name;
        public String state;
        public int components;
        public String message;
    }

    public String id;
    public String trigger;
    public String requestedBy;
    /** One of the constants above. */
    public String state = ACTIVE;
    public String startedAt;
    public String finishedAt;
    public String message = "";
    public int components;
    public long pagesSeen;
    public long pagesCounted;
    public long nodesVisited;
    public boolean snapshotWritten;
    public boolean published;
    public List<Project> projects = new ArrayList<Project>();
    public List<String> warnings = new ArrayList<String>();
}
