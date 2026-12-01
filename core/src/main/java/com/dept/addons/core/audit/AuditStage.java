package com.dept.addons.core.audit;

/** One step of a run. Each is its own Sling job topic, so a failure or restart repeats only that step. */
public enum AuditStage {

    PREPARE("prepare"),
    COMPONENTS("components"),
    USAGE("usage"),
    TEMPLATES("templates"),
    FRAGMENTS("fragments"),
    /** A derived run only: takes the results of a kept run instead of reading the repository. */
    DERIVE("derive"),
    ANALYSE("analyse"),
    REPORT("report"),
    FINALISE("finalise");

    public static final String TOPIC_PREFIX = "dept/addons/audit/";

    private final String id;

    AuditStage(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public String getTopic() {
        return TOPIC_PREFIX + id;
    }

    /** The stage with this id, or null. */
    public static AuditStage fromId(String id) {
        for (AuditStage stage : values()) {
            if (stage.id.equals(id)) {
                return stage;
            }
        }
        return null;
    }
}
