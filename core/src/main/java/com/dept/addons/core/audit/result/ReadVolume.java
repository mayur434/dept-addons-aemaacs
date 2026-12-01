package com.dept.addons.core.audit.result;

/** How much a run read, and how often it made room for others. */
public final class ReadVolume {

    public long indexHits;
    public int pages;
    public int resourceTypes;
    public int pauses;
    public long millisPaused;
}
