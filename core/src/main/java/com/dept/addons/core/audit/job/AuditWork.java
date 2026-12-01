package com.dept.addons.core.audit.job;

import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.analyse.AnalyseStage;
import com.dept.addons.core.audit.component.ComponentStages;
import com.dept.addons.core.audit.content.ContentStages;
import com.dept.addons.core.audit.content.EndRun;
import com.dept.addons.core.audit.content.MemoryGate;
import com.dept.addons.core.audit.report.ReportStage;
import com.dept.addons.core.audit.reuse.DeriveStage;
import com.dept.addons.core.audit.run.StageWork;
import java.time.Duration;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.apache.sling.api.resource.ResourceResolver;

/** Which class does the work of each stage. */
final class AuditWork implements StageWork {

    /** Closes a run as failed with a message for the person who started it. */
    interface Ender {
        void fail(ResourceResolver resolver, String runId, String why);
    }

    private final StageWork components;
    private final StageWork content;
    private final StageWork analyse;
    private final StageWork report;
    private final StageWork derive = new DeriveStage();
    private final Ender ender;
    /** Waits until there is memory for a stage that holds a whole run; gets the stop signal. */
    private final Consumer<BooleanSupplier> memory;

    AuditWork(AuditLimits limits, Duration maxRunTime, ContentStages.Environment environment, Ender ender) {
        this(new ComponentStages(limits, maxRunTime), new ContentStages(limits, maxRunTime, environment), new AnalyseStage(),
                new ReportStage(), ender, new MemoryGate(environment)::await);
    }

    AuditWork(StageWork components, StageWork content, StageWork analyse, StageWork report, Ender ender,
            Consumer<BooleanSupplier> memory) {
        this.memory = memory;
        this.components = components;
        this.content = content;
        this.analyse = analyse;
        this.report = report;
        this.ender = ender;
    }

    @Override
    public void run(ResourceResolver resolver, String runId, AuditStage stage, AuditRequest request, BooleanSupplier stop)
            throws Exception {
        try {
            work(resolver, runId, stage, request, stop);
        } catch (EndRun e) {
            // trying the stage again would end the same way: close the run now, and say why
            resolver.revert();
            ender.fail(resolver, runId, e.getMessage());
        }
    }

    private void work(ResourceResolver resolver, String runId, AuditStage stage, AuditRequest request, BooleanSupplier stop)
            throws Exception {
        switch (stage) {
            case COMPONENTS:
                components.run(resolver, runId, stage, request, stop);
                break;
            case USAGE:
            case TEMPLATES:
            case FRAGMENTS:
                content.run(resolver, runId, stage, request, stop);
                break;
            case DERIVE:
                memory.accept(stop);
                derive.run(resolver, runId, stage, request, stop);
                break;
            case ANALYSE:
                memory.accept(stop);
                analyse.run(resolver, runId, stage, request, stop);
                break;
            case REPORT:
                memory.accept(stop);
                report.run(resolver, runId, stage, request, stop);
                break;
            default:
                // prepare and finalise are the pipeline's own
                break;
        }
    }
}
