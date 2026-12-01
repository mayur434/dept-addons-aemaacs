package com.dept.addons.core.audit.report;

import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StageWork;
import com.dept.addons.core.audit.summary.BusinessSummary;
import com.dept.addons.core.audit.summary.Dates;
import com.dept.addons.core.audit.summary.SummaryCalculator;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.function.BooleanSupplier;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The report stage: reads the result of a run, writes its summary and its one workbook. It reads nothing else from the
 * repository than the run folders. Repeating it replaces the files.
 */
public final class ReportStage implements StageWork {

    private static final Logger LOG = LoggerFactory.getLogger(ReportStage.class);

    private final Clock clock;
    private final ExcelLimits limits;

    public ReportStage() {
        this(Clock.systemUTC(), ExcelLimits.DEFAULTS);
    }

    ReportStage(Clock clock, ExcelLimits limits) {
        this.clock = clock;
        this.limits = limits;
    }

    @Override
    public void run(ResourceResolver resolver, String runId, AuditStage stage, AuditRequest request, BooleanSupplier stop)
            throws Exception {
        if (stop.getAsBoolean()) {
            return;
        }
        AuditResult result = RunFiles.readShared(resolver, runId, AuditResult.FILE, AuditResult.class);
        if (result == null || result.version != AuditResult.VERSION) {
            throw new IOException("The result of run " + runId + " is missing or has another format");
        }
        BusinessSummary previous = PreviousSummary.find(resolver, runId, request, result.contentReadAt);
        BusinessSummary summary = SummaryCalculator.calculate(runId, result, previous);
        RunFiles.write(resolver, runId, BusinessSummary.FILE, summary);
        if (stop.getAsBoolean()) {
            return;
        }

        result.runId = runId;
        Instant now = clock.instant();
        Instant date = date(resolver, runId, result.contentReadAt, now);
        try {
            store(resolver, runId, ReportNames.base(result.projects, date), AuditWorkbook.of(result, summary, now), stop);
        } catch (Stopped e) {
            // the pipeline sees the same signal and closes the run as stopped
            LOG.info("Audit run {}: stopped while writing the workbook", runId);
        }
    }

    /** The day in the file names: when the content was read, else when the run was created. */
    private static Instant date(ResourceResolver resolver, String runId, String contentReadAt, Instant now) {
        Instant read = Dates.parse(contentReadAt);
        if (read != null) {
            return read;
        }
        AuditRun run = RunStore.find(resolver, runId);
        return run == null || run.getCreatedAt() == null ? now : run.getCreatedAt();
    }

    private void store(ResourceResolver resolver, String runId, String base, ReportBook book, BooleanSupplier stop)
            throws IOException {
        ReportFiles.Written written = ReportFiles.write(book, limits, stop);
        try (InputStream data = new FileInputStream(written.file)) {
            // one report per run: an earlier attempt may have left the other kind of file
            Resource other = resolver.getResource(RunStore.ROOT + "/" + runId + "/" + base
                    + (".xlsx".equals(written.extension) ? ".zip" : ".xlsx"));
            if (other != null) {
                resolver.delete(other);
            }
            RunFiles.writeBinary(resolver, runId, base + written.extension, written.mimeType, data);
            LOG.info("Audit run {}: wrote {}{} ({} bytes)", runId, base, written.extension, Long.valueOf(written.file.length()));
        } finally {
            written.delete();
        }
    }
}
