package com.dept.addons.core.audit.component;

import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StageWork;
import com.dept.addons.core.common.run.RunBudget;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.lang.reflect.Type;
import java.time.Duration;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The work of the components stage and of the component part of the analyse stage. The first reads {@code /apps} and stores
 * what it found; the second works on that file only. Both replace their file when repeated.
 */
public final class ComponentStages implements StageWork {

    /** Between the two stages. */
    static final String COMPONENTS_FILE = "stage-data/components.json.gz";
    /** The technical result of the run. */
    public static final String ANALYSIS_FILE = "analysis.json.gz";

    private static final Logger LOG = LoggerFactory.getLogger(ComponentStages.class);
    /** Far above what 2,000 components hold; it ends a walk that cannot end by itself. */
    private static final long MAX_NODES = 5000000L;
    private static final Type COMPONENT_LIST = new TypeToken<List<ComponentInfo>>() { }.getType();

    private final AuditLimits limits;
    private final Duration maxRunTime;

    public ComponentStages(AuditLimits limits, Duration maxRunTime) {
        this.limits = limits;
        this.maxRunTime = maxRunTime;
    }

    @Override
    public void run(ResourceResolver resolver, String runId, AuditStage stage, AuditRequest request, BooleanSupplier stop)
            throws IOException {
        if (!request.plan().contains(AuditStage.COMPONENTS)) {
            LOG.info("Audit run {}: stage {} has no work yet", runId, stage.getId());
        } else if (stage == AuditStage.COMPONENTS) {
            read(resolver, runId, request, stop);
        } else if (stage == AuditStage.ANALYSE) {
            analyse(resolver, runId, request);
        } else {
            LOG.info("Audit run {}: stage {} has no work yet", runId, stage.getId());
        }
    }

    private void read(ResourceResolver resolver, String runId, AuditRequest request, BooleanSupplier stop) throws IOException {
        RunBudget budget = RunBudget.standard(maxRunTime.toMillis(), MAX_NODES).stopWhen(stop);
        List<ComponentInfo> components = ComponentReader.read(resolver, request.getProjects(),
                request.getFocus().fingerprintsComponents(), limits.components, budget);
        RunFiles.write(resolver, runId, COMPONENTS_FILE, components);
        LOG.info("Audit run {}: read {} components ({} nodes)", runId, Integer.valueOf(components.size()), Long.valueOf(budget.visited()));
    }

    private void analyse(ResourceResolver resolver, String runId, AuditRequest request) throws IOException {
        List<ComponentInfo> components = RunFiles.read(resolver, runId, COMPONENTS_FILE, COMPONENT_LIST);
        if (components == null) {
            throw new IOException("The component list of run " + runId + " is missing");
        }
        ComponentAnalysis analysis = ComponentAnalysis.of(components, request.getComponents(), request.getComponentGroups(),
                request.getFocus().fingerprintsComponents());
        RunFiles.write(resolver, runId, ANALYSIS_FILE, analysis);
        RunStore.recordCounts(resolver, runId, analysis.counts);
    }
}
