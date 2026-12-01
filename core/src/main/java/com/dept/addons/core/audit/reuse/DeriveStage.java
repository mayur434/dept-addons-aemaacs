package com.dept.addons.core.audit.reuse;

import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.analyse.KeptData;
import com.dept.addons.core.audit.content.EndRun;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StageWork;
import java.io.IOException;
import java.util.function.BooleanSupplier;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The derive stage, in place of the reading and analyse stages of a derived run: analyses what the source run kept, for this
 * run's question. It reads the two run records and nothing of the content or the component code. Repeating it replaces the
 * result.
 */
public final class DeriveStage implements StageWork {

    private static final Logger LOG = LoggerFactory.getLogger(DeriveStage.class);

    /** @throws EndRun if the source cannot be used any more */
    @Override
    public void run(ResourceResolver resolver, String runId, AuditStage stage, AuditRequest request, BooleanSupplier stop)
            throws IOException {
        if (stop.getAsBoolean()) {
            return;
        }
        String source = Reuse.basedOn(RunStore.find(resolver, runId));
        if (source == null) {
            throw new EndRun("Stopped: this run does not say which earlier results it is made from.");
        }
        String problem = Reuse.sourceProblem(resolver, request, source);
        if (problem != null) {
            throw new EndRun("Stopped: " + problem + " Start a new analysis.");
        }
        AuditResult result = KeptData.replay(resolver, source, runId, request, stop);
        if (result == null) {
            // the pipeline sees the same signal and closes the run as stopped
            return;
        }
        RunFiles.write(resolver, runId, AuditResult.FILE, result);
        RunStore.recordCounts(resolver, runId, result.counts);
        RunStore.recordVolume(resolver, runId, result.volume);
        LOG.info("Audit run {}: derived from run {} ({})", runId, source, result.counts);
    }
}
