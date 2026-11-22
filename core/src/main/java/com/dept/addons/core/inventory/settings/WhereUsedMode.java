package com.dept.addons.core.inventory.settings;

/** What "where used" shows in the library. */
public enum WhereUsedMode {
    /** Published pages only (default): what visitors can actually reach. */
    PUBLISHED,
    /** Every page on Author, activated or not. Page paths of unpublished pages then appear in the snapshot. */
    ALL,
    /** Only the number of pages, no page list. */
    COUNTS_ONLY
}
