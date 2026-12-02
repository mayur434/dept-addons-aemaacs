package com.dept.addons.core.audit.content;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.run.RunState;
import com.google.gson.Gson;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Folders that are left out are never read, and folders of generated pages are read as a sample: a few pages stand for all of
 * them. Everything else in the run stays as it was.
 */
@ExtendWith(AemContextExtension.class)
class LeaveOutAndSampleTest {

    private static final String LOCATOR = SampleSite.HOME + "/locator";
    private static final int GENERATED = 12;

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);
    private ContentFixtures repository;

    @BeforeEach
    void site() {
        repository = new ContentFixtures(context);
        SampleSite.build(repository);
    }

    /** A folder of pages made by code, each with the same component, which no other page uses. */
    private void generatedPages() {
        repository.page(LOCATOR, "jcr:title", "Locator", "cq:template", SampleSite.PAGE_TEMPLATE, "sling:resourceType", "mysite/components/page");
        for (int i = 1; i <= GENERATED; i++) {
            String page = LOCATOR + String.format("/store-%02d", Integer.valueOf(i));
            repository.page(page, "jcr:title", "Store " + i, "cq:template", SampleSite.PAGE_TEMPLATE, "sling:resourceType",
                    "mysite/components/page");
            repository.node(page + "/jcr:content/locator", "sling:resourceType", "mysite/components/neverused");
        }
    }

    private AuditResult run(AuditRequest.Builder builder) throws IOException {
        repository.search.calls.clear();
        String id = repository.run(SampleSite.build(builder));
        assertEquals(RunState.SUCCEEDED, repository.record(id).getState(), repository.record(id).getMessage());
        return repository.result(id);
    }

    private static List<String> paths(AuditResult result) {
        List<String> paths = new ArrayList<String>();
        result.pages.forEach(p -> paths.add(p.path));
        return paths;
    }

    private static ComponentUsage usage(AuditResult result, String type) {
        return result.usage.stream().filter(u -> u.resourceType.equals(type)).findFirst().get();
    }

    /** What the pages, the components and the templates say, without what a run says about how it was made. */
    private static String findings(AuditResult result) {
        AuditResult copy = new Gson().fromJson(new Gson().toJson(result), AuditResult.class);
        copy.runId = "";
        copy.contentReadAt = "";
        copy.volume = null;
        copy.leaveOutFolders.clear();
        copy.sampledFolders.clear();
        copy.warnings.clear();
        copy.counts.clear();
        return new Gson().toJson(copy);
    }

    @Test
    void aFolderThatIsLeftOutIsNeverSearchedAndTheRestIsUnchanged() throws IOException {
        AuditResult without = run(SampleSite.complete());
        generatedPages();
        AuditResult left = run(SampleSite.complete().leaveOutFolder(LOCATOR));
        assertEquals(findings(without), findings(left));
        assertEquals(java.util.Collections.singletonList(LOCATOR), left.leaveOutFolders);
        assertTrue(left.warnings.stream().anyMatch(w -> w.contains(LOCATOR + " was left out")), left.warnings.toString());
        assertTrue(repository.search.calls.stream().noneMatch(c -> c.contains(" " + LOCATOR)), repository.search.calls.toString());
    }

    @Test
    void whateverIsUsedOnlyInALeftOutFolderShowsAsUnused() throws IOException {
        generatedPages();
        AuditResult everything = run(SampleSite.complete());
        assertEquals(GENERATED, usage(everything, "mysite/components/neverused").pages.size());
        AuditResult left = run(SampleSite.complete().leaveOutFolder(LOCATOR));
        assertEquals(0, usage(left, "mysite/components/neverused").instances);
        assertFalse(paths(left).stream().anyMatch(p -> p.startsWith(LOCATOR)));
    }

    @Test
    void aLeftOutFolderIsLeftOutWhateverTheSizeOfAQuery() throws IOException {
        generatedPages();
        String whole = findings(run(SampleSite.complete().leaveOutFolder(LOCATOR).leaveOutFolder(SampleSite.DRAFT)));
        for (int rows : new int[] {1, 2, 5}) {
            repository.limits = AuditLimits.DEFAULTS.withQueryRows(rows);
            AuditResult split = run(SampleSite.complete().leaveOutFolder(LOCATOR).leaveOutFolder(SampleSite.DRAFT));
            assertEquals(whole, findings(split), "at most " + rows + " rows a query");
            assertTrue(repository.search.calls.stream().noneMatch(c -> c.contains(" " + LOCATOR) || c.contains(" " + SampleSite.DRAFT)),
                    repository.search.calls.toString());
        }
    }

    @Test
    void aSampleReadsTheFirstFewPagesAndCountsTheRest() throws IOException {
        generatedPages();
        AuditResult sampled = run(SampleSite.complete().sampleFolder(LOCATOR));
        // the folder's own page, then the first pages in the order of their paths
        List<String> read = new ArrayList<String>();
        paths(sampled).stream().filter(p -> p.startsWith(LOCATOR)).forEach(read::add);
        assertEquals(java.util.Arrays.asList(LOCATOR, LOCATOR + "/store-01", LOCATOR + "/store-02", LOCATOR + "/store-03",
                LOCATOR + "/store-04"), read);
        assertEquals(java.util.Collections.singletonList(LOCATOR + " (5 of " + (GENERATED + 1) + " pages read)"), sampled.sampledFolders);
        assertTrue(sampled.warnings.stream().anyMatch(w -> w.contains(LOCATOR) && w.contains("were not read")), sampled.warnings.toString());
        // the component of the generated pages is used, on the pages that were read
        ComponentUsage used = usage(sampled, "mysite/components/neverused");
        assertEquals(4, used.pages.size());
        assertEquals(4, used.instances);
        // the folder as a whole was not asked about
        assertTrue(repository.search.calls.stream().noneMatch(c -> c.equals("RESOURCE_TYPES " + LOCATOR)), repository.search.calls.toString());
        assertTrue(repository.search.calls.stream().noneMatch(c -> c.startsWith("NODES_OF_TYPE " + LOCATOR + " ")), repository.search.calls.toString());
    }

    @Test
    void theRestOfTheSiteIsReadAsBeforeWhenAFolderIsSampled() throws IOException {
        AuditResult without = run(SampleSite.complete());
        generatedPages();
        AuditResult sampled = run(SampleSite.complete().sampleFolder(LOCATOR));
        List<String> others = new ArrayList<String>(paths(sampled));
        others.removeIf(p -> p.startsWith(LOCATOR));
        assertEquals(paths(without), others);
        for (ComponentUsage before : without.usage) {
            // the generated pages are made of these two as well
            if (!before.resourceType.equals("mysite/components/neverused") && !before.resourceType.equals("mysite/components/page")) {
                assertEquals(before.instances, usage(sampled, before.resourceType).instances, before.resourceType);
            }
        }
    }

    @Test
    void aFolderWithFewPagesIsReadWholeAndNothingIsSaidAboutLosingAnything() throws IOException {
        generatedPages();
        AuditResult sampled = run(SampleSite.complete().sampleFolder(SampleSite.ABOUT));
        assertTrue(paths(sampled).contains(SampleSite.DRAFT));
        assertTrue(sampled.warnings.stream().noneMatch(w -> w.contains("were not read")), sampled.warnings.toString());
    }

    @Test
    void aSampleAndTheStagesRepeatedAfterAFailureGiveTheSameResult() throws IOException {
        generatedPages();
        String whole = findings(run(SampleSite.complete().sampleFolder(LOCATOR)));
        int calls = repository.search.calls.size();
        repository.checkpointEvery = 1;
        for (int failing = 1; failing <= calls; failing += Math.max(4, calls / 6)) {
            repository.search.calls.clear();
            repository.search.failAt = failing;
            assertEquals(whole, findings(run(SampleSite.complete().sampleFolder(LOCATOR))), "failed at search " + failing);
        }
    }

    @Test
    void theNodesOfASampledFolderCountOnlyOnce() throws IOException {
        generatedPages();
        // a folder that is sampled inside a folder that is read: the surrounding search must not read it again
        AuditResult sampled = run(SampleSite.complete().sampleFolder(LOCATOR));
        assertEquals(4, usage(sampled, "mysite/components/neverused").instances);
    }
}
