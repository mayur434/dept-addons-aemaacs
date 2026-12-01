package com.dept.addons.core.audit.report;

/** One sheet of a report, independent of the file it is written to. */
abstract class ReportSheet {

    final String name;

    ReportSheet(String name) {
        this.name = name;
    }
}
