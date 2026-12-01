package com.dept.addons.core.audit.report;

/** How large a workbook sheet may get; tests use small values. */
final class ExcelLimits {

    /** Excel holds 1,048,576 rows; the rest is left for the headings. A longer table continues on another sheet. */
    static final int MAX_DATA_ROWS = 1000000;

    static final ExcelLimits DEFAULTS = new ExcelLimits(MAX_DATA_ROWS);

    final int dataRows;

    ExcelLimits(int dataRows) {
        this.dataRows = dataRows;
    }
}
