package com.dept.addons.core.audit.report;

/** How a cell looks. Colour only repeats what the text of the cell says, so the CSV files lose nothing. */
enum Look {
    BODY,
    STRONG,
    MUTED,
    /** The title band of a sheet. */
    TITLE,
    /** The line under a title band. */
    SUBTITLE,
    /** A very large figure. */
    HERO,
    SECTION,
    HEADER,
    /** The name of a fact beside its value. */
    LABEL,
    NOTE,
    GREEN,
    AMBER,
    RED,
    /** A rating that says nothing is wrong or right. */
    NEUTRAL
}
