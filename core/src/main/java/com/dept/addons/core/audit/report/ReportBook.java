package com.dept.addons.core.audit.report;

import java.util.ArrayList;
import java.util.List;

/** A report: its sheets in order, written as a workbook, or as CSV files with a Markdown summary. */
final class ReportBook {

    /** Such as "Component Audit"; shown in the footer of every printed page. */
    final String title;
    /** The sentence that says how old the content is; part of every report. */
    final String contentRead;
    final List<ReportSheet> sheets = new ArrayList<ReportSheet>();

    ReportBook(String title, String contentRead) {
        this.title = title;
        this.contentRead = contentRead;
    }

    <S extends ReportSheet> S add(S sheet) {
        sheets.add(sheet);
        return sheet;
    }

    /** The sheet with this name, or null. */
    ReportSheet sheet(String name) {
        for (ReportSheet sheet : sheets) {
            if (sheet.name.equals(name)) {
                return sheet;
            }
        }
        return null;
    }
}
