package com.dept.addons.core.audit.result;

/** The publication status recorded on Author; Publish is never asked. */
public enum PublishStatus {

    LIVE("live"),
    /** Published, and changed since. Counts as live. */
    LIVE_CHANGED("live-changed"),
    NOT_LIVE("not-live");

    private final String id;

    PublishStatus(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public static boolean isLive(String id) {
        return LIVE.id.equals(id) || LIVE_CHANGED.id.equals(id);
    }
}
