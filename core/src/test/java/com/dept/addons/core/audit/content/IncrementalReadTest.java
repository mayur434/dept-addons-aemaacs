package com.dept.addons.core.audit.content;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunState;
import com.google.gson.Gson;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * A run that reads only what changed gives the result of a run that reads everything, and does not ask the index for the
 * nodes of the types when it can vouch for them.
 */
@ExtendWith(AemContextExtension.class)
class IncrementalReadTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);
    private ContentFixtures repository;

    @BeforeEach
    void site() {
        repository = new ContentFixtures(context);
        SampleSite.build(repository);
        repository.fullReadEveryDays = 7;
    }

    private String run() throws IOException {
        return run(SampleSite.complete());
    }

    private String run(com.dept.addons.core.audit.AuditRequest.Builder builder) throws IOException {
        forgetRuns();
        repository.search.calls.clear();
        String id = repository.run(SampleSite.build(builder));
        assertEquals(RunState.SUCCEEDED, repository.record(id).getState(), repository.record(id).getMessage());
        return id;
    }

    /** What a person asking for many runs would wait for: here the limit of runs is not what is looked at. */
    private void forgetRuns() {
        try {
            context.resourceResolver().refresh();
            Resource gate = context.resourceResolver().getResource(AuditGate.PATH);
            gate.adaptTo(ModifiableValueMap.class).remove("runs");
            context.resourceResolver().commit();
        } catch (org.apache.sling.api.resource.PersistenceException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The result of a run that reads everything, whatever the setting says. */
    private String full() throws IOException {
        int days = repository.fullReadEveryDays;
        repository.fullReadEveryDays = 0;
        try {
            return comparable(run());
        } finally {
            repository.fullReadEveryDays = days;
        }
    }

    private String comparable(String id) throws IOException {
        AuditResult result = repository.result(id);
        result.runId = "";
        result.contentReadAt = "";
        result.volume = null;
        return new Gson().toJson(result);
    }

    private long nodeQueries() {
        return repository.search.calls.stream().filter(c -> c.startsWith("NODES_OF_TYPE")).count();
    }

    @Test
    void aSecondRunOfAnUnchangedSiteAsksTheIndexForNoNodes() throws IOException {
        String first = run();
        assertTrue(nodeQueries() > 0, "the first run reads everything");
        String second = run();

        assertEquals(0, nodeQueries(), "the nodes are taken from the first run");
        assertEquals(comparable(first), comparable(second));
        assertEquals(full(), comparable(second));
        AuditResult result = repository.result(second);
        assertTrue(result.volume.incremental);
        assertTrue(result.volume.pagesCarried > 0);
        assertFalse(repository.result(first).volume.incremental);
        // what the first run read in full is still the date of the last full read
        assertNotNull(RunFiles.read(context.resourceResolver(), second, ReadBase.FACTS, ReadBase.Facts.class));
    }

    @Test
    void aPageThatChangedIsReadAgainAndTheResultIsTheSame() throws IOException {
        run();
        repository.node(SampleSite.ABOUT + "/jcr:content/root/extra", "sling:resourceType", "mysite/components/button");
        repository.node(SampleSite.ABOUT + "/jcr:content/root/hero", "sling:resourceType", "mysite/components/neverused");
        repository.typed(SampleSite.ABOUT + "/jcr:content", "cq:PageContent", "cq:lastModified", ContentFixtures.time(20));
        repository.commit();

        String second = run();

        assertEquals(0, nodeQueries(), "the index vouches for the numbers");
        assertEquals(comparable(second), full());
        assertTrue(repository.result(second).volume.incremental);
    }

    @Test
    void aNewPageAndADeletedPageAreFollowed() throws IOException {
        run();
        repository.page(SampleSite.HOME + "/news", "jcr:title", "News", "cq:template", SampleSite.PAGE_TEMPLATE,
                "sling:resourceType", "mysite/components/page", "cq:lastModified", ContentFixtures.time(21));
        repository.node(SampleSite.HOME + "/news/jcr:content/hero", "sling:resourceType", "mysite/components/hero");
        repository.node(SampleSite.HOME + "/news/jcr:content/grid", "sling:resourceType", "wcm/foundation/components/responsivegrid");
        context.resourceResolver().delete(context.resourceResolver().getResource(SampleSite.DRAFT));
        repository.commit();

        String second = run();

        assertEquals(0, nodeQueries());
        assertEquals(comparable(second), full());
    }

    @Test
    void aChangeThatLeftTheDatesAloneIsFoundByTheNumbersOfTheIndex() throws IOException {
        run();
        // as a content package that brings its old dates, or a script, would do it
        repository.node(SampleSite.ABOUT + "/jcr:content/root/sneaked", "sling:resourceType", "mysite/components/neverused");
        repository.node(SampleSite.ABOUT + "/jcr:content/root/sneaked2", "sling:resourceType", "mysite/components/hero");
        repository.commit();

        String second = run();

        List<String> asked = new java.util.ArrayList<String>();
        for (String call : repository.search.calls) {
            if (call.startsWith("NODES_OF_TYPE")) {
                asked.add(call);
            }
        }
        assertEquals(comparable(second), full());
        // only the two types that moved, in every way they are written
        assertTrue(asked.size() >= 2 && asked.size() <= 4, asked.toString());
        assertTrue(asked.stream().allMatch(c -> c.contains("neverused") || c.contains("hero")), asked.toString());
    }

    @Test
    void aTypeThatNoLongerExistsAnywhereIsDropped() throws IOException {
        run();
        context.resourceResolver().delete(context.resourceResolver().getResource(SampleSite.HOME + "/jcr:content/ghost"));
        context.resourceResolver().delete(context.resourceResolver().getResource(SampleSite.DRAFT + "/jcr:content/ghost"));
        repository.commit();

        String second = run();

        assertEquals(comparable(second), full());
    }

    @Test
    void whenMoreThanAFifthOfThePagesChangedEverythingIsReadAgain() throws IOException {
        for (int i = 0; i < 120; i++) {
            repository.page(SampleSite.HOME + "/gen/p" + i, "jcr:title", "P" + i, "sling:resourceType", "mysite/components/page",
                    "cq:lastModified", ContentFixtures.time(3));
            repository.node(SampleSite.HOME + "/gen/p" + i + "/jcr:content/hero", "sling:resourceType", "mysite/components/hero");
        }
        repository.commit();
        run();
        // a quarter of 120 and more of the other pages changed
        for (int i = 0; i < 80; i++) {
            repository.typed(SampleSite.HOME + "/gen/p" + i + "/jcr:content", "cq:PageContent", "cq:lastModified", ContentFixtures.time(25));
        }
        repository.commit();

        String second = run();

        assertTrue(nodeQueries() > 0, "everything is asked for again");
        assertFalse(repository.result(second).volume.incremental);
        assertEquals(comparable(second), full());
    }

    @Test
    void aFewChangedPagesOfALargeSiteAreReadAgain() throws IOException {
        for (int i = 0; i < 120; i++) {
            repository.page(SampleSite.HOME + "/gen/p" + i, "jcr:title", "P" + i, "sling:resourceType", "mysite/components/page",
                    "cq:lastModified", ContentFixtures.time(3));
            repository.node(SampleSite.HOME + "/gen/p" + i + "/jcr:content/hero", "sling:resourceType", "mysite/components/hero");
        }
        repository.commit();
        run();
        for (int i = 0; i < 5; i++) {
            repository.node(SampleSite.HOME + "/gen/p" + i + "/jcr:content/more", "sling:resourceType", "mysite/components/button");
            repository.typed(SampleSite.HOME + "/gen/p" + i + "/jcr:content", "cq:PageContent", "cq:lastModified", ContentFixtures.time(25));
        }
        repository.commit();

        String second = run();

        assertEquals(0, nodeQueries());
        AuditResult result = repository.result(second);
        assertTrue(result.volume.incremental);
        assertTrue(result.volume.pagesReread >= 5 && result.volume.pagesReread < 30, "pages read again: " + result.volume.pagesReread);
        assertEquals(comparable(second), full());
    }

    @Test
    void aRunThatMayNotBeReadFromIsNotTakenAsABase() throws IOException {
        // a filter on the components: what is read depends on what was found
        run(SampleSite.focus(AuditFocus.COMPONENT_USAGE).component("mysite/components/hero"));
        String again = run(SampleSite.focus(AuditFocus.COMPONENT_USAGE).component("mysite/components/hero"));
        assertTrue(nodeQueries() > 0);
        assertFalse(repository.result(again).volume.incremental);

        // nothing but the code
        com.dept.addons.core.audit.AuditRequest.Builder code = com.dept.addons.core.audit.AuditRequest.builder(AuditFocus.CODE_HEALTH,
                "author1").project("mysite");
        run(code);
        assertFalse(repository.result(run(code)).volume.incremental);
    }

    @Test
    void aRunOfTheUsageOnlyAndOneOfTheFragmentsOnlyAreReadFromToo() throws IOException {
        for (AuditFocus focus : new AuditFocus[] {AuditFocus.COMPONENT_USAGE, AuditFocus.EXPERIENCE_FRAGMENTS}) {
            com.dept.addons.core.audit.AuditRequest.Builder builder = com.dept.addons.core.audit.AuditRequest.builder(focus, "author1")
                    .project("mysite").contentRoot("/content/mysite");
            if (focus == AuditFocus.EXPERIENCE_FRAGMENTS) {
                builder.experienceFragmentRoot("/content/experience-fragments/mysite");
            }
            run(builder);
            repository.node(SampleSite.HEADER + "/master/jcr:content/more", "sling:resourceType", "mysite/components/button");
            repository.node(SampleSite.ABOUT + "/jcr:content/root/more", "sling:resourceType", "mysite/components/button");
            repository.typed(SampleSite.HEADER + "/master/jcr:content", "cq:PageContent", "cq:lastModified", ContentFixtures.time(22));
            repository.typed(SampleSite.ABOUT + "/jcr:content", "cq:PageContent", "cq:lastModified", ContentFixtures.time(22));
            repository.commit();
            String second = run(builder);
            assertEquals(0, nodeQueries(), focus.getId());
            assertTrue(repository.result(second).volume.incremental, focus.getId());
            String again = comparable(second);
            int days = repository.fullReadEveryDays;
            repository.fullReadEveryDays = 0;
            assertEquals(comparable(run(builder)), again, focus.getId());
            repository.fullReadEveryDays = days;
        }
    }

    @Test
    void aRepeatedStageGoesOnAndKeepsEveryRecordOnce() throws IOException {
        run();
        repository.node(SampleSite.ABOUT + "/jcr:content/root/extra", "sling:resourceType", "mysite/components/button");
        repository.typed(SampleSite.ABOUT + "/jcr:content", "cq:PageContent", "cq:lastModified", ContentFixtures.time(20));
        // and one that no date shows
        repository.node(SampleSite.HOME + "/jcr:content/quiet", "sling:resourceType", "mysite/components/neverused");
        repository.commit();
        String whole = comparable(run());
        int calls = repository.search.calls.size();
        repository.checkpointEvery = 1;
        for (int failing = 1; failing <= calls; failing++) {
            forgetRuns();
            repository.search.calls.clear();
            repository.search.failAt = failing;
            String id = repository.run(SampleSite.build(SampleSite.complete()));
            assertEquals(RunState.SUCCEEDED, repository.record(id).getState(), "failed at search " + failing);
            assertEquals(whole, comparable(id), "failed at search " + failing);
        }
        for (int page = 1; page <= 12; page += 3) {
            forgetRuns();
            repository.search.calls.clear();
            repository.pagesAsked = 0;
            repository.failAtPage = page;
            String id = repository.run(SampleSite.build(SampleSite.complete()));
            assertEquals(RunState.SUCCEEDED, repository.record(id).getState(), "failed at page " + page);
            assertEquals(whole, comparable(id), "failed at page " + page);
        }
    }

    @Test
    void aStageCutShortAnywhereGoesOnAndKeepsEveryRecordOnce() throws Exception {
        run();
        repository.node(SampleSite.ABOUT + "/jcr:content/root/extra", "sling:resourceType", "mysite/components/button");
        repository.typed(SampleSite.ABOUT + "/jcr:content", "cq:PageContent", "cq:lastModified", ContentFixtures.time(20));
        repository.node(SampleSite.HOME + "/jcr:content/quiet", "sling:resourceType", "mysite/components/neverused");
        repository.commit();
        String whole = comparable(run());
        repository.checkpointEvery = 1;
        com.dept.addons.core.audit.AuditRequest request = SampleSite.build(SampleSite.complete());
        boolean cutAtLeastOnce = false;
        boolean cutWhileTakingOver = false;
        for (int cut = 1; cut <= 60; cut++) {
            forgetRuns();
            String id = repository.create(request);
            com.dept.addons.core.audit.run.StageWork stages = repository.stages();
            stages.run(context.resourceResolver(), id, com.dept.addons.core.audit.AuditStage.COMPONENTS, request, () -> false);
            final int at = cut;
            final int[] looks = new int[1];
            try {
                stages.run(context.resourceResolver(), id, com.dept.addons.core.audit.AuditStage.USAGE, request, () -> ++looks[0] == at);
            } catch (com.dept.addons.core.common.run.RunBudget.Aborted e) {
                cutAtLeastOnce = true;
                context.resourceResolver().revert();
                ContentData.State saved = StageData.state(context.resourceResolver(), id);
                cutWhileTakingOver |= saved != null && saved.done.contains(IncrementalUsage.DECIDED)
                        && !saved.done.contains(IncrementalUsage.CARRIED);
            }
            for (com.dept.addons.core.audit.AuditStage stage : new com.dept.addons.core.audit.AuditStage[] {
                    com.dept.addons.core.audit.AuditStage.USAGE, com.dept.addons.core.audit.AuditStage.TEMPLATES,
                    com.dept.addons.core.audit.AuditStage.FRAGMENTS, com.dept.addons.core.audit.AuditStage.ANALYSE}) {
                stages.run(context.resourceResolver(), id, stage, request, () -> false);
            }
            assertEquals(whole, comparable(id), "cut short at look " + cut);
        }
        assertTrue(cutAtLeastOnce, "the stage was cut short");
        assertTrue(cutWhileTakingOver, "and once while the records were taken over");
    }

    @Test
    void anOldFullReadMeansThatEverythingIsReadAgain() throws IOException {
        String first = run();
        ReadBase.Facts facts = RunFiles.read(context.resourceResolver(), first, ReadBase.FACTS, ReadBase.Facts.class);
        facts.fullReadAt = Instant.now().minus(Duration.ofDays(8)).toString();
        RunFiles.write(context.resourceResolver(), first, ReadBase.FACTS, facts);

        String second = run();

        assertTrue(nodeQueries() > 0);
        assertFalse(repository.result(second).volume.incremental);
        // and that run is a full read again, so the next one reads from it
        String third = run();
        assertEquals(0, nodeQueries());
        assertTrue(repository.result(third).volume.incremental);
    }

    @Test
    void theFullReadMovesOnlyWhenEverythingWasRead() throws IOException {
        String first = run();
        String second = run();
        ReadBase.Facts one = RunFiles.read(context.resourceResolver(), first, ReadBase.FACTS, ReadBase.Facts.class);
        ReadBase.Facts two = RunFiles.read(context.resourceResolver(), second, ReadBase.FACTS, ReadBase.Facts.class);
        assertEquals(one.fullReadAt, two.fullReadAt, "the second run only carried the first one's data");
        assertEquals(one.readAt.isEmpty(), false);
        assertFalse(one.readAt.equals(two.readAt));
    }

    @Test
    void withoutTheSettingEveryRunReadsEverything() throws IOException {
        repository.fullReadEveryDays = 0;
        run();
        String second = run();
        assertTrue(nodeQueries() > 0);
        assertFalse(repository.result(second).volume.incremental);
    }

    @Test
    void theEarlierRunStaysWhileTheRunThatReadsFromItIsUnfinished() throws IOException {
        String first = run();
        String second = repository.create(SampleSite.build(SampleSite.complete()));
        forgetRuns();
        // only as far as the first stage that reads
        repository.drive(second, repository.stages(), com.dept.addons.core.audit.AuditStage.PREPARE);
        assertTrue(repository.record(second).getSourceRunIds().contains(first));
    }
}
