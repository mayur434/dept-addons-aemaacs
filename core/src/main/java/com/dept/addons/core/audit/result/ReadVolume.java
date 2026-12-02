package com.dept.addons.core.audit.result;

/** How much a run read, and how often it made room for others. */
public final class ReadVolume {

    public long indexHits;
    public int pages;
    public int resourceTypes;
    public int pauses;
    public long millisPaused;
    /** True when the pages that did not change were taken from an earlier run instead of being read again. */
    public boolean incremental;
    /** Of an incremental run: the pages read again because they changed, and the pages taken over. */
    public int pagesReread;
    public int pagesCarried;
    /** Of an incremental run: when everything was last read in full, ISO-8601. */
    public String fullReadAt = "";
}
