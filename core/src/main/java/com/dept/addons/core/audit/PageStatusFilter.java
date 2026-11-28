package com.dept.addons.core.audit;

/** Which pages the reports show. "Live" is the publication status recorded on Author; Publish is never asked. */
public enum PageStatusFilter {

    ALL("all"),
    LIVE("live"),
    NOT_LIVE("not-live");

    private final String id;

    PageStatusFilter(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    /** @throws IllegalArgumentException if the id is not known */
    public static PageStatusFilter fromId(String id) {
        for (PageStatusFilter status : values()) {
            if (status.id.equals(id)) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown page status: " + id);
    }
}
