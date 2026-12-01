package com.dept.addons.core.audit.reuse;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.audit.ScheduleWindow;
import com.dept.addons.core.audit.content.ContentFixtures;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ReadVolume;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StagePipeline;
import com.dept.addons.core.audit.run.StageWork;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;

/** Whole runs, reading and derived, with the real stages (except the report) on a test repository. */
final class ReuseRuns {

    static final Duration WEEK = Duration.ofDays(7);
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();

    final ContentFixtures repository;
    final ResourceResolver resolver;
    final List<AuditStage> worked = new ArrayList<AuditStage>();
    final LinkedList<AuditStage> queued = new LinkedList<AuditStage>();
    RunCap cap = RunCap.of(10, 24);
    final StagePipeline pipeline;

    ReuseRuns(ContentFixtures repository) {
        this.repository = repository;
        this.resolver = repository.context.resourceResolver();
        final StageWork reading = repository.stages();
        final StageWork derive = new DeriveStage();
        StageWork work = (r, runId, stage, request, stop) -> {
            worked.add(stage);
            (stage == AuditStage.DERIVE ? derive : reading).run(r, runId, stage, request, stop);
        };
        this.pipeline = new StagePipeline((stage, run) -> queued.add(stage), (r, run) -> Collections.<String>emptyList(), work,
                (r, request) -> null, (r, pause) -> "alert",
                (r, run, request, now) -> Reuse.coverageProblem(r, request, run.getBasedOnRunId(), WEEK, now), Clock.systemUTC());
    }

    static AuditRequest build(AuditRequest.Builder builder) {
        return builder.build(AuditLimits.DEFAULTS);
    }

    StagePipeline.Rules rules() {
        return new StagePipeline.Rules(true, cap, Duration.ofHours(2), Duration.ofHours(3),
                ScheduleWindow.of("Asia/Kolkata", 0, 24));
    }

    StagePipeline.Outcome step(String id, AuditStage stage) {
        return pipeline.execute(resolver, id, stage, rules(), () -> false, false);
    }

    void drive(String id) {
        queued.clear();
        step(id, AuditStage.PREPARE);
        for (int steps = 0; !queued.isEmpty() && steps < 30; steps++) {
            step(id, queued.removeFirst());
        }
    }

    /** Empties the run limit's ledger, so that a test may read the repository as often as it needs. */
    void forgetRuns() throws PersistenceException {
        resolver.refresh();
        resolver.getResource(AuditGate.PATH).adaptTo(ModifiableValueMap.class).remove("runs");
        resolver.commit();
    }

    /** A run that reads the repository, finished successfully. */
    String read(AuditRequest request) throws IOException {
        forgetRuns();
        repository.commit();
        String id = RunStore.create(resolver, request, Instant.now()).getId();
        drive(id);
        assertEquals(RunState.SUCCEEDED, run(id).getState(), run(id).getMessage());
        return id;
    }

    String derive(AuditRequest request, String source) throws IOException {
        String id = Reuse.createDerived(resolver, request, source, WEEK, Instant.now()).getId();
        drive(id);
        assertEquals(RunState.SUCCEEDED, run(id).getState(), run(id).getMessage());
        return id;
    }

    AuditRun run(String id) {
        resolver.refresh();
        return RunStore.find(resolver, id);
    }

    /** The result without what must differ: the run, what was read from the repository, and when. */
    String comparable(AuditResult result) {
        result.runId = "";
        result.volume = new ReadVolume();
        if (!result.contentReadAt.isEmpty()) {
            result.contentReadAt = "then";
        }
        return JSON.toJson(result);
    }

    String comparable(String runId) throws IOException {
        return comparable(repository.result(runId));
    }

    boolean covers(String source, AuditRequest request) {
        return Reuse.coverageProblem(resolver, request, source, WEEK, Instant.now()) == null;
    }
}
