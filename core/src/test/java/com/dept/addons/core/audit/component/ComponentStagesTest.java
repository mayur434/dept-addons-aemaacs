package com.dept.addons.core.audit.component;

import static com.dept.addons.core.audit.component.ComponentFixtures.file;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.audit.ScheduleWindow;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StagePipeline;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** A whole run with the real component work. */
@ExtendWith(AemContextExtension.class)
class ComponentStagesTest {

    private final AemContext context = new AemContext();
    private final LinkedList<AuditStage> queued = new LinkedList<AuditStage>();
    private final ComponentStages work = new ComponentStages(AuditLimits.DEFAULTS, Duration.ofHours(1));
    private final StagePipeline pipeline = new StagePipeline((stage, id) -> queued.add(stage),
            (resolver, run) -> Collections.<String>emptyList(), work, (resolver, request) -> null,
            (resolver, pause) -> "alert", Clock.systemUTC());
    private final StagePipeline.Rules rules = new StagePipeline.Rules(true, RunCap.of(10, 24), Duration.ofHours(2),
            Duration.ofHours(3), ScheduleWindow.of("Asia/Kolkata", 0, 24));

    @BeforeEach
    void repository() {
        AuditFixtures.repository(context);
        for (String project : new String[] {"brand-a", "brand-b"}) {
            file(context, "/apps/" + project + "/components/content/hero/hero.html", "<div></div>");
        }
        ComponentFixtures.commit(context);
    }

    private String drain(AuditRequest request) throws IOException {
        String id = RunStore.create(context.resourceResolver(), request, Instant.now()).getId();
        pipeline.execute(context.resourceResolver(), id, AuditStage.PREPARE, rules, () -> false, true);
        while (!queued.isEmpty()) {
            pipeline.execute(context.resourceResolver(), id, queued.removeFirst(), rules, () -> false, true);
        }
        return id;
    }

    private ComponentAnalysis analysis(String id) throws IOException {
        return RunFiles.read(context.resourceResolver(), id, ComponentStages.ANALYSIS_FILE, ComponentAnalysis.class);
    }

    @Test
    void aCodeHealthRunStoresTheAnalysisAndItsCounts() throws IOException {
        String id = drain(AuditRequest.builder(AuditFocus.CODE_HEALTH, "author1").project("brand-a").project("brand-b")
                .build(AuditLimits.DEFAULTS));
        AuditRun run = RunStore.find(context.resourceResolver(), id);
        assertEquals(RunState.SUCCEEDED, run.getState(), run.getMessage());
        assertEquals(Integer.valueOf(4), run.getCounts().get("components"));
        assertEquals(Integer.valueOf(4), run.getCounts().get("custom"));
        assertEquals(Integer.valueOf(2), run.getCounts().get("sharedNames"));
        ComponentAnalysis analysis = analysis(id);
        assertEquals(4, analysis.components.size());
        assertTrue(analysis.components.get(0).fileHashes.isEmpty(), "fingerprints are not kept");
        assertEquals(2, analysis.duplicates.size());
        assertNull(context.resourceResolver().getResource(RunStore.ROOT + "/" + id + "/stage-data"), "stage data is removed");
    }

    @Test
    void aRepeatedStageReplacesItsFile() throws Exception {
        String id = RunStore.create(context.resourceResolver(), AuditFixtures.usage("author1"), Instant.now()).getId();
        AuditRequest request = AuditFixtures.usage("author1");
        work.run(context.resourceResolver(), id, AuditStage.COMPONENTS, request, () -> false);
        work.run(context.resourceResolver(), id, AuditStage.COMPONENTS, request, () -> false);
        work.run(context.resourceResolver(), id, AuditStage.ANALYSE, request, () -> false);
        work.run(context.resourceResolver(), id, AuditStage.ANALYSE, request, () -> false);
        ComponentAnalysis analysis = analysis(id);
        assertEquals(2, analysis.components.size());
        assertEquals(false, analysis.duplicatesChecked, "component usage does not compare files");
        assertNotNull(context.resourceResolver().getResource(RunStore.ROOT + "/" + id + "/analysis.json.gz/jcr:content"));
    }

    @Test
    void aFocusWithoutComponentsStoresNothing() throws IOException {
        String id = drain(AuditRequest.builder(AuditFocus.TEMPLATE_USAGE, "author1").project("brand-a")
                .contentRoot("/content/brand-a").build(AuditLimits.DEFAULTS));
        assertEquals(RunState.SUCCEEDED, RunStore.find(context.resourceResolver(), id).getState());
        assertNull(analysis(id));
        assertEquals(Collections.emptyMap(), RunStore.find(context.resourceResolver(), id).getCounts());
    }
}
