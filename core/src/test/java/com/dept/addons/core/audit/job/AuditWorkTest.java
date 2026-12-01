package com.dept.addons.core.audit.job;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditPause;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.audit.ScheduleWindow;
import com.dept.addons.core.audit.content.EndRun;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StagePipeline;
import com.dept.addons.core.audit.run.StageWork;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class AuditWorkTest {

    private final AemContext context = new AemContext();

    @Test
    void aStageThatCannotGoOnFailsTheRunWithItsMessageAndIsNotRepeated() throws Exception {
        AuditFixtures.repository(context);
        List<AuditStage> queued = new ArrayList<AuditStage>();
        List<AuditStage> worked = new ArrayList<AuditStage>();
        StageWork nothing = (resolver, id, stage, request, stop) -> worked.add(stage);
        StageWork tooLarge = (resolver, id, stage, request, stop) -> {
            throw new EndRun("Stopped: too large for one run, select fewer projects or narrow the filters.");
        };
        AtomicReference<StagePipeline> pipeline = new AtomicReference<StagePipeline>();
        AuditWork work = new AuditWork(nothing, tooLarge, nothing, nothing,
                (resolver, id, why) -> pipeline.get().abandon(resolver, id, why), stop -> { });
        pipeline.set(new StagePipeline((stage, id) -> queued.add(stage), (resolver, run) -> Collections.<String>emptyList(), work,
                (resolver, request) -> null, (resolver, pause) -> "alert", Clock.systemUTC()));
        StagePipeline.Rules rules = new StagePipeline.Rules(true, RunCap.of(10, 24), Duration.ofHours(2), Duration.ofHours(3),
                ScheduleWindow.of("Asia/Kolkata", 0, 24));
        String id = RunStore.create(context.resourceResolver(), AuditFixtures.usage("author1"), Instant.now()).getId();

        for (AuditStage stage : new AuditStage[] {AuditStage.PREPARE, AuditStage.COMPONENTS}) {
            pipeline.get().execute(context.resourceResolver(), id, stage, rules, () -> false, false);
        }
        assertEquals(StagePipeline.Outcome.DONE,
                pipeline.get().execute(context.resourceResolver(), id, AuditStage.USAGE, rules, () -> false, false));

        AuditRun run = RunStore.find(context.resourceResolver(), id);
        assertEquals(RunState.FAILED, run.getState());
        assertTrue(run.getMessage().startsWith("Stopped: too large for one run"), run.getMessage());
        assertEquals(1, AuditPause.read(context.resourceResolver()).failures.size());
        assertEquals(java.util.Arrays.asList(AuditStage.COMPONENTS, AuditStage.USAGE), queued, "nothing after the failed stage");
        assertNull(context.resourceResolver().getResource(RunStore.ROOT + "/" + id + "/stage-data"));
    }

    @Test
    void theStagesThatHoldAWholeRunStartOnlyWhenThereIsMemory() throws Exception {
        List<AuditStage> worked = new ArrayList<AuditStage>();
        List<String> failed = new ArrayList<String>();
        StageWork nothing = (resolver, id, stage, request, stop) -> worked.add(stage);
        AuditWork work = new AuditWork(nothing, nothing, nothing, nothing, (resolver, id, why) -> failed.add(why), stop -> {
            throw new EndRun("no memory");
        });
        for (AuditStage stage : new AuditStage[] {AuditStage.ANALYSE, AuditStage.DERIVE, AuditStage.REPORT}) {
            work.run(context.resourceResolver(), "run", stage, AuditFixtures.usage("author1"), () -> false);
        }
        assertEquals(java.util.Arrays.asList("no memory", "no memory", "no memory"), failed);
        assertTrue(worked.isEmpty(), worked.toString());
        // the other stages watch the memory themselves, or need little
        work.run(context.resourceResolver(), "run", AuditStage.USAGE, AuditFixtures.usage("author1"), () -> false);
        assertEquals(Collections.singletonList(AuditStage.USAGE), worked);
    }
}
