package com.dept.addons.core.audit.analyse;

import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.component.ComponentStages;
import com.dept.addons.core.audit.content.ContentData;
import com.dept.addons.core.audit.content.StageData;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StageWork;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The analyse stage: reads only the stage files of a run and writes its result, replacing it when repeated. It also keeps
 * what was read ({@link KeptData}), so that a later question can be answered without reading it again.
 */
public final class AnalyseStage implements StageWork {

    private static final Logger LOG = LoggerFactory.getLogger(AnalyseStage.class);

    @Override
    public void run(ResourceResolver resolver, String runId, AuditStage stage, AuditRequest request, BooleanSupplier stop)
            throws IOException {
        List<AuditStage> plan = request.plan();
        final Assembly assembly = new Assembly(runId, request);
        boolean keep = KeptData.wanted(resolver, runId);
        List<ComponentInfo> components = new ArrayList<ComponentInfo>();
        if (plan.contains(AuditStage.COMPONENTS)) {
            components = ComponentStages.stored(resolver, runId);
            if (keep) {
                KeptData.keepComponents(resolver, runId, components);
            }
            assembly.components(components);
        }
        ContentData.State state = null;
        ContentData.Templates templates = null;
        final List<ContentData.Reference> references = new ArrayList<ContentData.Reference>();
        if (request.getFocus().readsContent()) {
            state = StageData.state(resolver, runId);
            templates = StageData.templates(resolver, runId);
            if (state == null || templates == null) {
                throw new IOException("The content read by run " + runId + " is missing");
            }
            assembly.content(state, templates);
            StageData.each(resolver, runId, state, StageData.PAGES, ContentData.Page.class, new Consumer<ContentData.Page>() {
                @Override
                public void accept(ContentData.Page page) {
                    assembly.page(page);
                }
            });
            StageData.each(resolver, runId, state, StageData.USAGE, ContentData.Hit.class, new Consumer<ContentData.Hit>() {
                @Override
                public void accept(ContentData.Hit hit) {
                    assembly.hit(hit);
                }
            });
            StageData.each(resolver, runId, state, StageData.REFERENCES, ContentData.Reference.class,
                    new Consumer<ContentData.Reference>() {
                        @Override
                        public void accept(ContentData.Reference reference) {
                            references.add(reference);
                            assembly.reference(reference);
                        }
                    });
        }
        AuditResult result = assembly.result();
        if (keep) {
            KeptData.keep(resolver, runId, request, components, state, templates, assembly, references);
        }
        RunFiles.write(resolver, runId, AuditResult.FILE, result);
        RunStore.recordCounts(resolver, runId, result.counts);
        RunStore.recordVolume(resolver, runId, result.volume);
        LOG.info("Audit run {}: analysed ({})", runId, result.counts);
    }
}
