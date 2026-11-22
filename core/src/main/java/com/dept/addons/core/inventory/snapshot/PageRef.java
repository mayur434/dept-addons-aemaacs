package com.dept.addons.core.inventory.snapshot;

/** A page that uses a component. Only pages under /content are accepted; in the default mode only published pages are passed in. */
public final class PageRef {

    public final String path;
    public final String title;

    public PageRef(String path, String title) {
        this.path = path;
        this.title = title;
    }
}
