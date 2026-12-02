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
    public static final long MIN_INDEX_HITS = 100000L;
    public static final long DEFAULT_INDEX_HITS = 1000000L;
    /** Kept below the 100,000 nodes one query may read on Cloud Service, so counting the pages never hits that limit. */
    public static final int MAX_PAGES = 50000;

    /**
     * The most rows one query may return before its folder is split into its sub-folders. Far below the 100,000 nodes one
     * query may read on Cloud Service.
     */
    public static final int QUERY_ROWS = 20000;
    private static final int MAX_QUERY_ROWS = 50000;

    /**
     * The most (page, component type) pairs of one run: for each page, each different component on it counts once. The
     * analyse, derive and report stages hold all of them in memory, so this bounds the heap a run needs. Measured with 50,000
     * pages of 10 components each: at most 251 bytes a pair to analyse (every component unresolved; 167 otherwise) and about
     * 100 to report. A run at the limit therefore holds about 120 MB, and passed both in a 256 MB heap. It still covers
     * 5,000 pages of 100 components, or 20,000 of 25.
     */
    public static final int MAX_PAGE_PAIRS = 500000;

    public static final AuditLimits DEFAULTS =
            new AuditLimits(MAX_COMPONENTS, MAX_FOLDERS, DEFAULT_INDEX_HITS, MAX_PAGES, QUERY_ROWS, MAX_PAGE_PAIRS);

    public final int components;
    public final int folders;
    public final long indexHits;
    /** Pages in all selected folders together. */
    public final int pages;
    public final int queryRows;

    public final int pagePairs;

    private AuditLimits(int components, int folders, long indexHits, int pages, int queryRows, int pagePairs) {
        this.components = components;
        this.folders = folders;
        this.indexHits = indexHits;
        this.pages = pages;
        this.queryRows = queryRows;
        this.pagePairs = pagePairs;
    }

    /** These limits with another page limit, which is cut to the maximum; zero or less means the maximum. */
    public AuditLimits withPages(int limit) {
        return new AuditLimits(components, folders, indexHits, limit <= 0 ? MAX_PAGES : Math.min(limit, MAX_PAGES), queryRows,
                pagePairs);
    }

    /** These limits with another limit of search results, cut to the allowed range; zero or less means the default. */
    public AuditLimits withIndexHits(long limit) {
        long hits = limit <= 0 ? DEFAULT_INDEX_HITS : Math.max(MIN_INDEX_HITS, Math.min(limit, MAX_INDEX_HITS));
        return new AuditLimits(components, folders, hits, pages, queryRows, pagePairs);
    }

    /** These limits with another partition size of queries; zero or less means the default. */
    public AuditLimits withQueryRows(int rows) {
        return new AuditLimits(components, folders, indexHits, pages, rows <= 0 ? QUERY_ROWS : Math.min(rows, MAX_QUERY_ROWS),
                pagePairs);
    }

    /** These limits with a lower limit of (page, component type) pairs; zero or less, or a higher value, changes nothing. */
    public AuditLimits withPagePairs(int limit) {
        return new AuditLimits(components, folders, indexHits, pages, queryRows,
                limit <= 0 ? pagePairs : Math.min(limit, pagePairs));
    }

    /** A value of zero or less means the default; a value above the maximum is cut to the maximum. */
    public static AuditLimits of(int components, int folders, long indexHits) {
        return new AuditLimits(
                components <= 0 ? MAX_COMPONENTS : Math.min(components, MAX_COMPONENTS),
                folders <= 0 ? MAX_FOLDERS : Math.min(folders, MAX_FOLDERS),
                indexHits <= 0 ? DEFAULT_INDEX_HITS : Math.min(indexHits, MAX_INDEX_HITS), MAX_PAGES, QUERY_ROWS, MAX_PAGE_PAIRS);
    }
}
