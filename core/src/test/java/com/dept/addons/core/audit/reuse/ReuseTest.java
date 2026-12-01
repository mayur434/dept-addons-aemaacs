package com.dept.addons.core.audit.reuse;

import static com.dept.addons.core.audit.reuse.ReuseRuns.WEEK;
import static com.dept.addons.core.audit.reuse.ReuseRuns.build;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.AuditPause;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.PageStatusFilter;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.audit.analyse.ReuseFacts;
import com.dept.addons.core.audit.content.ContentFixtures;
import com.dept.addons.core.audit.content.ReuseSites;
import com.dept.addons.core.audit.report.ReportStage;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.Housekeeping;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.summary.BusinessSummary;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class ReuseTest {

    private final AemContext context = new AemContext();
    private ContentFixtures repository;
    private ReuseRuns runs;
    private final AuditRequest wide = build(ReuseSites.complete());
    private final AuditRequest usage = build(ReuseSites.focus(AuditFocus.COMPONENT_USAGE));

    @BeforeEach
    void site() {
        repository = new ContentFixtures(context);
        ReuseSites.sample(repository);
        runs = new ReuseRuns(repository);
    }

    private List<Reuse.Candidate> candidates(Instant now) {
        return Reuse.candidates(runs.resolver, usage, WEEK, now);
    }

    private AuditRun create(String source) throws PersistenceException {
        return Reuse.createDerived(runs.resolver, usage, source, WEEK, Instant.now());
    }

    private String refusal(String source) {
        return assertThrows(IllegalStateException.class, () -> create(source)).getMessage();
    }

    private void change(String path, String name, Object value) throws PersistenceException {
        runs.resolver.refresh();
        ModifiableValueMap values = runs.resolver.getResource(path).adaptTo(ModifiableValueMap.class);
        if (value == null) {
            values.remove(name);
        } else {
            values.put(name, value);
        }
        runs.resolver.commit();
    }

    private static String record(String id) {
        return RunStore.ROOT + "/" + id;
    }

    private int runsLeft(RunCap cap) {
        return AuditGate.state(runs.resolver, cap, Duration.ofHours(3), Instant.now()).runsLeft;
    }

    @Test
    void candidatesAreOfferedNewestContentFirst() throws IOException {
        String first = runs.read(wide);
        String second = runs.read(usage);
        List<Reuse.Candidate> found = candidates(Instant.now());
        assertEquals(Arrays.asList(second, first), Arrays.asList(found.get(0).runId, found.get(1).runId));
        assertEquals(AuditFocus.COMPLETE, found.get(1).focus);
        assertEquals("author1", found.get(1).requestedBy);
        assertEquals(repository.result(first).contentReadAt, found.get(1).contentReadAt.toString());
    }

    @Test
    void oldContentIsNotReused() throws IOException {
        String source = runs.read(wide);
        Instant read = Instant.parse(repository.result(source).contentReadAt);
        assertEquals(1, candidates(read.plus(WEEK)).size());
        assertTrue(candidates(read.plus(WEEK).plusSeconds(1)).isEmpty());
        assertTrue(Reuse.coverageProblem(runs.resolver, usage, source, WEEK, read.plus(Duration.ofDays(8))).contains("more than 7 days"));
    }

    @Test
    void resultsOfAnotherVersionDeletedRunsAndUnfinishedRunsAreNotReused() throws IOException {
        String source = runs.read(wide);
        change(record(source), "addonVersion", "0.0.1");
        assertTrue(candidates(Instant.now()).isEmpty());
        assertTrue(refusal(source).startsWith("That earlier audit was made by another version"), refusal(source));
        change(record(source), "addonVersion", "unbundled");
        assertEquals(1, candidates(Instant.now()).size());

        ReuseFacts facts = RunFiles.read(runs.resolver, source, ReuseFacts.FILE, ReuseFacts.class);
        facts.addonVersion = "0.0.1";
        RunFiles.write(runs.resolver, source, ReuseFacts.FILE, facts);
        assertTrue(candidates(Instant.now()).isEmpty());
        facts.addonVersion = "unbundled";
        RunFiles.write(runs.resolver, source, ReuseFacts.FILE, facts);

        RunStore.requestDelete(runs.resolver, source, "lead");
        assertTrue(candidates(Instant.now()).isEmpty());
        assertTrue(refusal(source).contains("not kept any more"));
        change(record(source), "deleteRequestedBy", null);
        change(record(source), "state", RunState.FAILED.name());
        assertTrue(candidates(Instant.now()).isEmpty());
        assertTrue(refusal("nothing").contains("Start a new analysis."));
    }

    @Test
    void aRunThatWarnedAnswersOnlyTheSameReading() throws IOException {
        String source = runs.read(wide);
        ReuseFacts facts = RunFiles.read(runs.resolver, source, ReuseFacts.FILE, ReuseFacts.class);
        facts.readWarnings = true;
        RunFiles.write(runs.resolver, source, ReuseFacts.FILE, facts);
        assertTrue(runs.covers(source, build(ReuseSites.complete().pageStatus(PageStatusFilter.LIVE))));
        assertTrue(!runs.covers(source, usage));
    }

    @Test
    void aStoppedRunKeepsNothingForReuse() throws IOException {
        String id = repository.create(wide);
        runs.step(id, AuditStage.PREPARE);
        while (runs.queued.getFirst() != AuditStage.REPORT) {
            runs.step(id, runs.queued.removeFirst());
        }
        assertNotNull(runs.resolver.getResource(record(id) + "/reuse-data"));
        RunStore.requestStop(runs.resolver, id, "lead");
        runs.step(id, AuditStage.REPORT);
        assertEquals(RunState.STOPPED, runs.run(id).getState());
        assertNull(runs.resolver.getResource(record(id) + "/reuse-data"));
        assertTrue(candidates(Instant.now()).isEmpty());
    }

    @Test
    void aDerivedRunReadsNoContentAndSaysWhenItWasRead() throws Exception {
        String source = runs.read(wide);
        String expected = runs.comparable(runs.read(usage));
        // nothing is left to read
        for (String gone : new String[] {"/content", "/conf", "/apps"}) {
            Resource tree = runs.resolver.getResource(gone);
            runs.resolver.delete(tree);
        }
        runs.resolver.commit();
        int searches = repository.search.calls.size();
        runs.worked.clear();
        runs.cap = RunCap.of(1, 72);
        runs.forgetRuns();

        String id = create(source).getId();
        assertEquals(source, Reuse.basedOn(runs.run(id)));
        assertEquals(Instant.parse(repository.result(source).contentReadAt).truncatedTo(ChronoUnit.MILLIS),
                runs.run(id).getBasedOnReadAt());
        assertEquals(Collections.singletonList(source), runs.run(id).getSourceRunIds());
        assertEquals(Arrays.asList(AuditStage.PREPARE, AuditStage.DERIVE, AuditStage.REPORT, AuditStage.FINALISE),
                runs.run(id).getPlan(usage));
        runs.drive(id);
        assertEquals(RunState.SUCCEEDED, runs.run(id).getState(), runs.run(id).getMessage());
        assertEquals(Arrays.asList(AuditStage.DERIVE, AuditStage.REPORT), runs.worked);
        assertEquals(4, runs.run(id).getStageLog().size());
        assertEquals(searches, repository.search.calls.size());
        assertEquals(1, runsLeft(runs.cap), "a derived run is not counted");
        assertNull(AuditGate.holder(runs.resolver));
        assertEquals(expected, runs.comparable(id));
        assertTrue(!runs.run(id).getCounts().isEmpty());

        new ReportStage().run(runs.resolver, id, AuditStage.REPORT, usage, () -> false);
        BusinessSummary summary = RunFiles.read(runs.resolver, id, BusinessSummary.FILE, BusinessSummary.class);
        assertEquals(repository.result(source).contentReadAt, summary.contentReadAt);
    }

    @Test
    void theRunLimitRefusesAReadingRunButNotADerivedOne() throws IOException {
        String source = runs.read(wide);
        runs.cap = RunCap.of(1, 72);
        String reading = repository.create(usage);
        runs.drive(reading);
        assertEquals(RunState.REJECTED, runs.run(reading).getState());
        runs.derive(usage, source);
    }

    @Test
    void aDerivedRunIsNeverASource() throws IOException {
        String source = runs.read(wide);
        String derived = runs.derive(usage, source);
        assertEquals(0, runs.run(derived).getVolume().indexHits, "a derived run read nothing, and its record says so");
        assertTrue(runs.run(source).getVolume().indexHits > 0);
        assertNull(runs.resolver.getResource(record(derived) + "/reuse-data"));
        assertEquals(1, candidates(Instant.now()).size());
        assertTrue(refusal(derived).contains("cannot be used again"));
    }

    @Test
    void anIdenticalQuestionIsNotStartedTwice() throws IOException {
        String source = runs.read(wide);
        assertNull(Reuse.activeSameQuestion(runs.resolver, usage));
        String first = create(source).getId();
        // the same, whoever asks
        AuditRequest again = build(AuditRequest.builder(AuditFocus.COMPONENT_USAGE, "someone").project("mysite")
                .contentRoot("/content/mysite"));
        assertEquals(first, Reuse.activeSameQuestion(runs.resolver, again));
        assertNull(Reuse.activeSameQuestion(runs.resolver, build(ReuseSites.focus(AuditFocus.COMPONENT_USAGE)
                .pageStatus(PageStatusFilter.LIVE))));
        assertEquals("The same audit is already queued or running.", refusal(source));
        // two stored at the same moment: the later one is refused
        String second = RunStore.createDerived(runs.resolver, again, source, Instant.now(), Instant.now().plusSeconds(1)).getId();
        runs.step(second, AuditStage.PREPARE);
        assertEquals(RunState.REJECTED, runs.run(second).getState());
        assertTrue(runs.run(second).getMessage().contains("same audit is already queued"), runs.run(second).getMessage());
        RunStore.requestStop(runs.resolver, first, "lead");
        assertNull(Reuse.activeSameQuestion(runs.resolver, usage));
    }

    @Test
    void marking_aRunAsDerivedDoesNotEscapeTheChecks() throws IOException {
        String templates = runs.read(build(ReuseSites.focus(AuditFocus.TEMPLATE_USAGE)));
        String forged = RunStore.createDerived(runs.resolver, usage, templates, Instant.now(), Instant.now()).getId();
        runs.worked.clear();
        runs.drive(forged);
        assertEquals(RunState.REJECTED, runs.run(forged).getState());
        assertTrue(runs.run(forged).getMessage().contains("do not cover this selection"), runs.run(forged).getMessage());
        assertTrue(runs.worked.isEmpty());
        assertEquals(0, AuditPause.read(runs.resolver).failures.size());
    }

    @Test
    void aRunLetInWithoutBeingCountedCannotGoOnToReadContent() throws IOException {
        String source = runs.read(wide);
        String id = create(source).getId();
        runs.step(id, AuditStage.PREPARE);
        change(record(id), "basedOnRunId", null);
        change(record(id), "stage", AuditStage.USAGE.getId());
        runs.worked.clear();
        runs.step(id, AuditStage.USAGE);
        assertEquals(RunState.FAILED, runs.run(id).getState());
        assertTrue(runs.worked.isEmpty());
    }

    @Test
    void aDerivedRunNeverRunsAReadingStage() throws IOException {
        String source = runs.read(wide);
        String id = create(source).getId();
        runs.step(id, AuditStage.PREPARE);
        change(record(id), "stage", AuditStage.USAGE.getId());
        runs.worked.clear();
        runs.step(id, AuditStage.USAGE);
        assertEquals(RunState.FAILED, runs.run(id).getState());
        assertTrue(runs.worked.isEmpty());
    }

    @Test
    void aSourceThatIsGoneEndsTheDerivedRunWithAPlainMessage() throws IOException {
        String source = runs.read(wide);
        String waiting = create(source).getId();
        runs.resolver.delete(runs.resolver.getResource(record(source)));
        runs.resolver.commit();
        runs.drive(waiting);
        assertEquals(RunState.REJECTED, runs.run(waiting).getState());
        assertEquals("Not started: the earlier audit these results come from is not kept any more.", runs.run(waiting).getMessage());
    }

    @Test
    void aSourceThatGoesWhileTheDerivedRunRunsFailsItAndCountsAsAFailure() throws Exception {
        String source = runs.read(wide);
        String id = create(source).getId();
        runs.step(id, AuditStage.PREPARE);
        runs.resolver.delete(runs.resolver.getResource(record(source)));
        runs.resolver.commit();
        DeriveStage stage = new DeriveStage();
        RuntimeException end = assertThrows(RuntimeException.class,
                () -> stage.run(runs.resolver, id, AuditStage.DERIVE, usage, () -> false));
        assertEquals("Stopped: the earlier audit these results come from is not kept any more. Start a new analysis.",
                end.getMessage());
    }

    @Test
    void aStoppedDeriveStageWritesNothing() throws Exception {
        String source = runs.read(wide);
        String id = create(source).getId();
        runs.step(id, AuditStage.PREPARE);
        new DeriveStage().run(runs.resolver, id, AuditStage.DERIVE, usage, () -> true);
        assertNull(repository.result(id));
    }

    @Test
    void pauseAndTheLockHoldForDerivedRuns() throws IOException {
        String source = runs.read(wide);
        String running = repository.create(wide);
        runs.step(running, AuditStage.PREPARE);
        String busy = create(source).getId();
        runs.step(busy, AuditStage.PREPARE);
        assertTrue(runs.run(busy).getMessage().contains("another audit is running"), runs.run(busy).getMessage());
        runs.pipeline.abandon(runs.resolver, running, "broke");
        AuditPause.noteFailure(runs.resolver, "x", "broke", Instant.now());
        runs.resolver.commit();
        String paused = create(source).getId();
        runs.step(paused, AuditStage.PREPARE);
        assertTrue(runs.run(paused).getMessage().contains("paused"), runs.run(paused).getMessage());
    }

    @Test
    void theCleanUpKeepsTheSourceWhileTheDerivedRunWaits() throws IOException {
        String source = runs.read(wide);
        String derived = create(source).getId();
        RunStore.requestDelete(runs.resolver, source, "lead");
        Instant now = Instant.now();
        Housekeeping.run(runs.resolver, runs.pipeline, 10, Duration.ofDays(90), Duration.ofHours(3), now);
        assertNotNull(runs.run(source));
        // asked to be deleted meanwhile, it still serves the run that was already stored
        runs.drive(derived);
        assertEquals(RunState.SUCCEEDED, runs.run(derived).getState(), runs.run(derived).getMessage());
        Housekeeping.run(runs.resolver, runs.pipeline, 10, Duration.ofDays(90), Duration.ofHours(3), now);
        assertNull(runs.run(source));
    }
}
