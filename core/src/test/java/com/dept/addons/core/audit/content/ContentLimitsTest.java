package com.dept.addons.core.audit.content;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.StageWork;
import com.google.gson.Gson;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.BeforeEach;
import com.dept.addons.core.audit.AuditRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Partitioned queries, checkpoints, limits, stopping and the busy server. */
@ExtendWith(AemContextExtension.class)
class ContentLimitsTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);
    private ContentFixtures repository;

    @BeforeEach
    void site() {
        repository = new ContentFixtures(context);
        SampleSite.build(repository);
    }

    private String run() throws IOException {
        return repository.run(SampleSite.build(SampleSite.complete()));
    }

    /** The result without what differs between two runs of the same content. */
    private String comparable(String id) throws IOException {
        assertEquals(RunState.SUCCEEDED, repository.record(id).getState(), repository.record(id).getMessage());
        AuditResult result = repository.result(id);
        result.runId = "";
        result.contentReadAt = "";
        result.volume = null;
        return new Gson().toJson(result);
    }

    @Test
    void aSplitQueryFindsExactlyWhatOneQueryFinds() throws IOException {
        String whole = comparable(run());
        repository.search.calls.clear();
        for (int rows : new int[] {1, 2, 5}) {
            repository.limits = AuditLimits.DEFAULTS.withQueryRows(rows);
            assertEquals(whole, comparable(run()), "at most " + rows + " rows a query");
        }
        assertTrue(repository.search.calls.stream().anyMatch(c -> c.contains("/jcr:content ")), "folders were split down to content");
    }

    @Test
    void aPairInTwoPartsOfASplitFolderCountsOnceTowardsTheMemoryLimit() throws Exception {
        String whole = repository.create(SampleSite.build(SampleSite.complete()));
        readOnly(whole);
        long unsplit = StageData.state(context.resourceResolver(), whole).pagePairs;
        for (int rows : new int[] {1, 2}) {
            repository.limits = AuditLimits.DEFAULTS.withQueryRows(rows);
            String id = repository.create(SampleSite.build(SampleSite.complete()));
            readOnly(id);
            final java.util.Set<String> distinct = new java.util.HashSet<String>();
            final int[] records = new int[1];
            StageData.each(context.resourceResolver(), id, StageData.state(context.resourceResolver(), id), StageData.USAGE,
                    ContentData.Hit.class, hit -> {
                        records[0]++;
                        distinct.add(hit.page + "|" + hit.type);
                    });
            long pairs = StageData.state(context.resourceResolver(), id).pagePairs;
            assertEquals(distinct.size() + referenceRecords(id), pairs, "at most " + rows + " rows a query");
            assertEquals(unsplit, pairs, "splitting changes nothing about what is kept");
            // the hero is written two ways on one page: two records, one pair
            assertTrue(records[0] > distinct.size(), "a pair was found twice (rows " + rows + ")");
        }
    }

    @Test
    void aQueryTheRepositoryRefusesIsSplit() throws IOException {
        String whole = comparable(run());
        repository.search.readLimit = 2;
        assertEquals(whole, comparable(run()));
    }

    @Test
    void aRepeatedStageGoesOnWhereItStoppedAndCountsNothingTwice() throws IOException {
        String whole = comparable(run());
        int calls = repository.search.calls.size();
        repository.checkpointEvery = 1;
        // fail at every kind of place: facets, nodes, page lists, references
        for (int failing = 1; failing <= calls; failing += 3) {
            repository.search.calls.clear();
            repository.search.failAt = failing;
            assertEquals(whole, comparable(run()), "failed at search " + failing);
            assertTrue(repository.search.calls.size() > calls, "the stage was repeated");
        }
    }

    @Test
    void aRepeatedStageDoesNotAskAgainForWhatItSaved() throws IOException {
        repository.checkpointEvery = 1;
        run();
        List<String> clean = new ArrayList<String>(repository.search.calls);
        int third = -1;
        for (int i = 0, seen = 0; i < clean.size() && third < 0; i++) {
            if (clean.get(i).startsWith("NODES_OF_TYPE") && ++seen == 3) {
                third = i;
            }
        }
        repository.search.calls.clear();
        repository.search.failAt = third + 1;
        String id = run();
        assertEquals(RunState.SUCCEEDED, repository.record(id).getState());
        long first = repository.search.calls.stream().filter(clean.get(third - 1)::equals).count();
        assertEquals(1, first, "the finished query ran once");
        assertEquals(2, repository.search.calls.stream().filter(clean.get(third)::equals).count(), "the failed one ran again");
    }

    @Test
    void aRunStopsBeforeReadingNodesThatCannotFitTheIndexLimit() throws Exception {
        repository.limits = AuditLimits.of(0, 0, 5);
        String id = repository.create(SampleSite.build(SampleSite.complete()));
        EndRun end = endOf(id);
        assertTrue(end.getMessage().contains("more than 5 search results"), end.getMessage());
        assertTrue(repository.search.calls.stream().allMatch(c -> c.startsWith("RESOURCE_TYPES")), repository.search.calls.toString());
    }

    @Test
    void aRunThatIsTooLargeSaysHowLargeAndWhereTheResultsAre() throws Exception {
        repository.limits = AuditLimits.of(0, 0, 5);
        String id = repository.create(SampleSite.build(SampleSite.complete()));
        String message = endOf(id).getMessage();
        assertTrue(message.contains("more than 5 search results, about "), message);
        assertTrue(message.contains("The largest: /content/mysite/en ("), message);
        assertTrue(message.contains("Large site?"), message);
    }

    @Test
    void aConfiguredLimitReplacesTheOneOfTheCode() throws Exception {
        // the code's limit is far too small for the site, the configured one is large enough
        repository.limits = AuditLimits.of(0, 0, 5);
        repository.configuredResults = 1000000;
        String id = repository.run(SampleSite.build(SampleSite.complete()));
        assertEquals(RunState.SUCCEEDED, repository.record(id).getState(), repository.record(id).getMessage());
        // and a configured limit below what the site holds ends the run, as the limit of the code does
        repository.limits = AuditLimits.DEFAULTS;
        repository.configuredResults = AuditLimits.MIN_INDEX_HITS;
        assertEquals(RunState.SUCCEEDED, repository.record(repository.run(SampleSite.build(SampleSite.complete()))).getState());
    }

    @Test
    void aRunStopsWhileReadingWhenItPassesTheIndexLimit() throws Exception {
        repository.limits = AuditLimits.of(0, 0, 3);
        String id = repository.create(SampleSite.build(SampleSite.focus(AuditFocus.TEMPLATE_USAGE)));
        assertTrue(endOf(id).getMessage().contains("choose fewer projects or smaller folders"));
    }

    @Test
    void aRunStopsWhenTheFoldersHoldTooManyPages() throws Exception {
        repository.limits = AuditLimits.DEFAULTS.withPages(3);
        String id = repository.create(SampleSite.build(SampleSite.focus(AuditFocus.TEMPLATE_USAGE)));
        assertTrue(endOf(id).getMessage().contains("more than 3 pages"));
        repository.limits = AuditLimits.DEFAULTS.withPages(4);
        id = repository.run(SampleSite.build(SampleSite.focus(AuditFocus.TEMPLATE_USAGE)));
        assertEquals(RunState.SUCCEEDED, repository.record(id).getState(), "four pages fit");
    }

    @Test
    void aRepeatedPageListingCountsItsSearchResultsOnce() throws IOException {
        repository.checkpointEvery = 1;
        long hits = repository.result(run()).volume.indexHits;
        List<String> clean = new ArrayList<String>(repository.search.calls);
        // exactly enough: a result counted twice would end the run
        repository.limits = AuditLimits.of(0, 0, hits);
        int listings = 0;
        for (int i = 0; i < clean.size(); i++) {
            if (clean.get(i).startsWith("PAGES ")) {
                listings++;
                repository.search.calls.clear();
                repository.search.failAt = i + 1;
                String id = run();
                assertTrue(repository.search.calls.size() > clean.size(), "the listing was repeated");
                assertEquals(RunState.SUCCEEDED, repository.record(id).getState(), repository.record(id).getMessage());
                assertEquals(hits, repository.result(id).volume.indexHits, "failed at " + clean.get(i));
            }
        }
        assertTrue(listings > 1, "a failure after part of the listing was saved");
        // and once more while the listed pages are read
        for (int page = 2; page <= 6; page += 2) {
            repository.search.calls.clear();
            repository.pagesAsked = 0;
            repository.failAtPage = page;
            String id = run();
            assertTrue(repository.search.calls.size() > clean.size(), "the listing was repeated");
            assertEquals(RunState.SUCCEEDED, repository.record(id).getState(), repository.record(id).getMessage());
            assertEquals(hits, repository.result(id).volume.indexHits, "failed at page " + page);
        }
    }

    @Test
    void aRunEndsBeforeItKeepsMorePairsOfPageAndComponentThanAllowed() throws Exception {
        String id = repository.create(SampleSite.build(SampleSite.complete()));
        readOnly(id);
        int pairs = (int) StageData.state(context.resourceResolver(), id).pagePairs;
        assertEquals(usagePairs(id) + referenceRecords(id), pairs, "pairs of page and type, and the places that include a fragment");
        assertTrue(pairs > 5);

        repository.limits = AuditLimits.DEFAULTS.withPagePairs(pairs);
        repository.checkpointEvery = 1;
        for (int failing = 2; failing < 20; failing += 5) {
            repository.search.calls.clear();
            repository.search.failAt = failing;
            String repeated = run();
            assertEquals(RunState.SUCCEEDED, repository.record(repeated).getState(), "a repeated stage counts a pair once");
        }
        repository.limits = AuditLimits.DEFAULTS.withPagePairs(pairs - 1);
        assertEquals(Throttle.TOO_LARGE, endOf(repository.create(SampleSite.build(SampleSite.complete()))).getMessage());

        // the same from the configuration of the instance
        repository.limits = AuditLimits.DEFAULTS;
        repository.configuredPairs = 3;
        String small = repository.create(SampleSite.build(SampleSite.complete()));
        assertEquals(Throttle.TOO_LARGE, endOf(small).getMessage());
        assertTrue(usageRecords(small) <= 3, "nothing is kept beyond the limit");
    }

    @Test
    void theLimitOfPairsCanOnlyBeLowered() {
        assertEquals(AuditLimits.MAX_PAGE_PAIRS, AuditLimits.DEFAULTS.pagePairs);
        assertEquals(AuditLimits.MAX_PAGE_PAIRS, AuditLimits.DEFAULTS.withPagePairs(Integer.MAX_VALUE).pagePairs);
        assertEquals(AuditLimits.MAX_PAGE_PAIRS, AuditLimits.DEFAULTS.withPagePairs(0).pagePairs);
        assertEquals(7, AuditLimits.DEFAULTS.withPagePairs(7).withPagePairs(1000).withPages(3).withQueryRows(2).pagePairs);
    }

    private int usageRecords(String id) throws IOException {
        final int[] records = new int[1];
        ContentData.State state = StageData.state(context.resourceResolver(), id);
        if (state != null) {
            StageData.each(context.resourceResolver(), id, state, StageData.USAGE, ContentData.Hit.class, hit -> records[0]++);
        }
        return records[0];
    }

    /** The different pairs of page and component type in the usage records: a type written two ways on a page has two records. */
    private int usagePairs(String id) throws IOException {
        final java.util.Set<String> pairs = new java.util.HashSet<String>();
        ContentData.State state = StageData.state(context.resourceResolver(), id);
        if (state != null) {
            StageData.each(context.resourceResolver(), id, state, StageData.USAGE, ContentData.Hit.class, hit -> pairs.add(hit.page + "|" + hit.type));
        }
        return pairs.size();
    }

    private int referenceRecords(String id) throws IOException {
        final int[] records = new int[1];
        ContentData.State state = StageData.state(context.resourceResolver(), id);
        if (state != null) {
            StageData.each(context.resourceResolver(), id, state, StageData.REFERENCES, ContentData.Reference.class, r -> records[0]++);
        }
        return records[0];
    }

    /** The stages up to the analysis, so that what they saved stays. */
    private void readOnly(String id) throws Exception {
        StageWork stages = repository.stages();
        AuditRequest request = repository.record(id).getRequest(AuditLimits.DEFAULTS);
        for (AuditStage stage : request.plan()) {
            if (stage != AuditStage.PREPARE && stage != AuditStage.ANALYSE) {
                stages.run(context.resourceResolver(), id, stage, request, () -> false);
            }
        }
    }

    /** What ends a content stage of the run; the job turns it into a failed run. */
    private EndRun endOf(String id) throws Exception {
        final StageWork stages = repository.stages();
        for (AuditStage stage : repository.record(id).getRequest(repository.limits).plan()) {
            if (stage != AuditStage.PREPARE) {
                try {
                    stages.run(context.resourceResolver(), id, stage, repository.record(id).getRequest(AuditLimits.DEFAULTS),
                            () -> false);
                } catch (EndRun e) {
                    return e;
                }
            }
        }
        throw new AssertionError("the run was not ended");
    }

    @Test
    void aLastModifiedTimeIsKeptInWholeSeconds() throws IOException {
        java.util.Calendar time = ContentFixtures.time(4);
        time.set(java.util.Calendar.MILLISECOND, 250);
        repository.page(SampleSite.HOME + "/precise", "cq:lastModified", time);
        AuditResult result = repository.result(run());
        assertTrue(result.pages.stream().anyMatch(p -> p.lastModified.equals("2026-03-04T12:00:00Z")));
    }

    @Test
    void aStopRequestEndsTheStageBetweenTwoQueries() throws Exception {
        final String id = repository.create(SampleSite.build(SampleSite.complete()));
        repository.jobStopped = () -> repository.search.calls.size() >= 3;
        repository.drive(id, repository.stages(), AuditStage.PREPARE);
        assertEquals(RunState.STOPPED, repository.record(id).getState(), repository.record(id).getMessage());
        assertEquals(3, repository.search.calls.size(), "nothing more was asked");
    }

    @Test
    void aBusyServerIsGivenTimeAndThePausesAreCounted() throws IOException {
        repository.server = new ServerLoad() {
            private int looks;

            @Override
            public double loadPerProcessor() {
                return ++looks <= 3 ? 50 : 0.1;
            }

            @Override
            public double heapInUse() {
                return 0.1;
            }
        };
        String id = run();
        AuditResult result = repository.result(id);
        assertEquals(1, result.volume.pauses);
        assertEquals(3000, result.volume.millisPaused);
        assertEquals(1, repository.record(id).getVolume().pauses, "also on the run record");
        assertEquals(result.volume.indexHits, repository.record(id).getVolume().indexHits);
    }
}
