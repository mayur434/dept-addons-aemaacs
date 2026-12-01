package com.dept.addons.core.audit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.summary.BusinessSummary;
import com.dept.addons.core.audit.summary.SummaryCalculator;
import java.io.IOException;
import java.time.Instant;
import org.apache.poi.ss.usermodel.Workbook;
import org.junit.jupiter.api.Test;

/**
 * Opens the generated workbook and works out every figure again from the input data, without the code that made it; see
 * {@link Reconciliation}.
 */
class ReconciliationTest {

    private static final Instant NOW = Instant.parse("2026-11-30T11:00:00Z");

    private static void reconcile(AuditResult result) throws IOException {
        BusinessSummary summary = SummaryCalculator.calculate(result.runId, result, null);
        try (Workbook book = Workbooks.write(AuditWorkbook.of(result, summary, NOW))) {
            Reconciliation.check(book, result, summary);
        }
    }

    @Test
    void everyFigureOfARichResultAgreesWithTheDataAndWithTheSummary() throws IOException {
        AuditResult result = RichResult.complete();
        BusinessSummary summary = SummaryCalculator.calculate(result.runId, result, null);
        // the fixture holds what the checks are about
        assertTrue(summary.duplication.identicalPairs > summary.duplication.identicalComponents / 2);
        assertTrue(summary.duplication.nearPairs > 0);
        assertTrue(summary.duplication.similarPairs > 0);
        assertTrue(summary.metrics.stream().filter(v -> v.value > 0).count() > 20, "most measures count something");

        reconcile(result);
    }

    @Test
    void theSmallSampleAgreesToo() throws IOException {
        reconcile(com.dept.addons.core.audit.summary.SampleResult.complete());
    }
}
