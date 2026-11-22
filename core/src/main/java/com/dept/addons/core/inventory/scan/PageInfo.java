package com.dept.addons.core.inventory.scan;

/** What the walk learned about one page. */
public final class PageInfo {

    public final String path;
    public final String title;
    /** True when the last replication action recorded on the page is an activation. */
    public final boolean published;

    public PageInfo(String path, String title, boolean published) {
        this.path = path;
        this.title = title;
        this.published = published;
    }
}
