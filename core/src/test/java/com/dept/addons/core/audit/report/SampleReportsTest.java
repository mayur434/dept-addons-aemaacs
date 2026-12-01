package com.dept.addons.core.audit.report;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.summary.BusinessSummary;
import com.dept.addons.core.audit.summary.SummaryCalculator;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Writes a sample workbook, of invented projects, to {@code target/sample-reports} to be opened and looked at. */
class SampleReportsTest {

    private static final Instant NOW = Instant.parse("2026-11-30T11:00:00Z");

    @Test
    void writesTheWorkbook() throws IOException {
        AuditResult earlier = RichResult.of(180);
        earlier.contentReadAt = "2026-10-31T09:00:00Z";
        earlier.fragments.remove(0);
        BusinessSummary previous = SummaryCalculator.calculate("20261031-090000-0000aaaa", earlier, null);
        AuditResult result = RichResult.complete();
        BusinessSummary summary = SummaryCalculator.calculate(result.runId, result, previous);

        File folder = new File("target/sample-reports");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        File file = new File(folder, ReportNames.base(result.projects, NOW) + ".xlsx");
        try (OutputStream out = new FileOutputStream(file)) {
            XlsxWriter.write(AuditWorkbook.of(result, summary, NOW), out, ExcelLimits.DEFAULTS, () -> false);
        }
        assertTrue(file.length() > 0);
    }
}
