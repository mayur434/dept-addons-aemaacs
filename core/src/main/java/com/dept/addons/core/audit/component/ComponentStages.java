package com.dept.addons.core.audit.component;

import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.run.RunFiles;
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
 * The work of the components stage: it reads {@code /apps} and stores what it found, replacing its file when repeated. The
 * later stages work on that file.
 */
public final class ComponentStages implements StageWork {

    /** Between the stages. */
    static final String COMPONENTS_FILE = "stage-data/components.json.gz";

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
        if (stage != AuditStage.COMPONENTS || !request.plan().contains(AuditStage.COMPONENTS)) {
            LOG.info("Audit run {}: stage {} reads no components", runId, stage.getId());
            return;
        }
        RunBudget budget = RunBudget.standard(maxRunTime.toMillis(), MAX_NODES).stopWhen(stop);
        List<ComponentInfo> components = ComponentReader.read(resolver, request.getProjects(),
                request.getFocus().fingerprintsComponents(), limits.components, budget);
        RunFiles.write(resolver, runId, COMPONENTS_FILE, components);
        LOG.info("Audit run {}: read {} components ({} nodes)", runId, Integer.valueOf(components.size()), Long.valueOf(budget.visited()));
    }

    /** Every component the components stage of this run read, whatever the request's filters. */
    public static List<ComponentInfo> stored(ResourceResolver resolver, String runId) throws IOException {
        List<ComponentInfo> components = RunFiles.read(resolver, runId, COMPONENTS_FILE, COMPONENT_LIST);
        if (components == null) {
            throw new IOException("The component list of run " + runId + " is missing");
        }
        return components;
    }
}
