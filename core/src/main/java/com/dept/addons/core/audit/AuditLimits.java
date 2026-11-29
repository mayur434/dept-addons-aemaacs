package com.dept.addons.core.audit;

/**
 * The size limits of one run (scope document, section 15.7). The maximums are fixed in code; configuration may choose a
 * smaller value but can never go above them.
 */
public final class AuditLimits {

    public static final int MAX_PROJECTS = 4;
    public static final int MAX_COMPONENTS = 2000;
    public static final int MAX_FOLDERS = 20;
    public static final long MAX_INDEX_HITS = 2000000L;
    public static final long DEFAULT_INDEX_HITS = 1000000L;
    /** Kept below the 100,000 nodes one query may read on Cloud Service, so counting the pages never hits that limit. */
    public static final int MAX_PAGES = 50000;

    public static final AuditLimits DEFAULTS = new AuditLimits(MAX_COMPONENTS, MAX_FOLDERS, DEFAULT_INDEX_HITS, MAX_PAGES);

    public final int components;
    public final int folders;
    public final long indexHits;
    /** Pages in all selected folders together. */
    public final int pages;

    private AuditLimits(int components, int folders, long indexHits, int pages) {
        this.components = components;
        this.folders = folders;
        this.indexHits = indexHits;
        this.pages = pages;
    }

    /** These limits with another page limit, which is cut to the maximum; zero or less means the maximum. */
    public AuditLimits withPages(int limit) {
        return new AuditLimits(components, folders, indexHits, limit <= 0 ? MAX_PAGES : Math.min(limit, MAX_PAGES));
    }

    /** A value of zero or less means the default; a value above the maximum is cut to the maximum. */
    public static AuditLimits of(int components, int folders, long indexHits) {
        return new AuditLimits(
                components <= 0 ? MAX_COMPONENTS : Math.min(components, MAX_COMPONENTS),
                folders <= 0 ? MAX_FOLDERS : Math.min(folders, MAX_FOLDERS),
                indexHits <= 0 ? DEFAULT_INDEX_HITS : Math.min(indexHits, MAX_INDEX_HITS), MAX_PAGES);
    }
}
