package com.dept.addons.core.inventory.refresh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.inventory.scan.RunBudget;
import com.dept.addons.core.inventory.scan.ScanConfig;
import com.dept.addons.core.inventory.settings.DetailSection;
import com.dept.addons.core.inventory.settings.InventorySettings;
import com.dept.addons.core.inventory.settings.ProjectSettings;
import com.dept.addons.core.inventory.settings.ScheduleSettings;
import com.dept.addons.core.inventory.settings.WhereUsedMode;
import com.dept.addons.core.inventory.snapshot.ProjectStatus;
import com.dept.addons.core.support.TestAem;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;

@ExtendWith(AemContextExtension.class)
class RefreshRunTest {

    private static final Instant NOW = Instant.parse("2026-11-22T10:00:00Z");
    private final AemContext context = new AemContext(ResourceResolverType.JCR_MOCK);

    /** Components hero and text under /apps/acme; pages home (activated, hero and text) and draft (hero). */
    @BeforeEach
    void site() {
        for (String c : new String[] {"hero", "text"}) {
            context.create().resource("/apps/acme/components/content/" + c, "jcr:primaryType", "cq:Component", "componentGroup", "G", "jcr:title", c);
        }
        TestAem.registerReplicationStatus(context);
        page("/content/acme/home", "Activate");
        page("/content/acme/draft", null);
        context.create().resource("/content/acme/home/jcr:content/root/a", "sling:resourceType", "acme/components/content/hero");
        context.create().resource("/content/acme/home/jcr:content/root/b", "sling:resourceType", "/apps/acme/components/content/text");
        context.create().resource("/content/acme/draft/jcr:content/root/a", "sling:resourceType", "acme/components/content/hero");
        hits.put("acme/components/content/hero", Arrays.asList("/content/acme/home/jcr:content/root/a", "/content/acme/draft/jcr:content/root/a"));
        hits.put("acme/components/content/text", Arrays.asList("/content/acme/home/jcr:content/root/b"));
        statements = TestAem.registerQueryHits(context, hits);
    }

    private List<String> statements;
    private final Map<String, List<String>> hits = new HashMap<String, List<String>>();

    private void page(String path, String action) {
        Map<String, Object> props = new HashMap<String, Object>();
        props.put("jcr:title", path.substring(path.lastIndexOf('/') + 1));
        if (action != null) {
            props.put("cq:lastReplicationAction", action);
        }
        context.create().page(path, "/conf/acme/settings/wcm/templates/x", props);
    }

    private static InventorySettings settings(WhereUsedMode mode, ProjectSettings... projects) {
        return new InventorySettings(1, "Library", "Desc", "/content/dept-addons", "component-library", Arrays.asList(projects),
                ScheduleSettings.OFF, false, Collections.<String>emptyList(), mode, 100, 60);
    }

    private RefreshResult run(InventorySettings s) {
        return RefreshRun.run(context.resourceResolver(), null, s, ScanConfig.defaults(), TestAem.unlimited(), NOW, "0.1.0");
    }

    private static String library(RefreshResult r) {
        return new String(r.files.library(), StandardCharsets.UTF_8);
    }

    private static String usage(RefreshResult r, String project) {
        byte[] bytes = r.files.usageFiles().get("usage-" + project + ".json");
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    @Test
    void aSuccessfulRunProducesTheSnapshotWithPublishedUsage() {
        RefreshResult r = run(settings(WhereUsedMode.PUBLISHED, ProjectSettings.defaultsFor("acme")));
        assertNotNull(r.files);
        assertEquals(2, r.components);
        String library = library(r);
        assertTrue(library.contains("\"key\":\"acme:content/hero\""), library);
        assertTrue(library.contains("\"usageCount\":1"), "hero is on the activated home page only: " + library);
        assertTrue(library.contains("\"state\":\"ok\"") && library.contains("\"componentCount\":2"), library);
        assertTrue(library.contains("\"assetRoot\":\"/content/dam/acme/catalog\""), library);
        assertTrue(library.contains("\"version\":\"0.1.0\""), library);
        assertTrue(library.contains("\"detailSections\":[\"business\",\"authors\",\"tech\"]"), library);
    }

    @Test
    void aPageThatUsesTheAppsSpellingOfTheResourceTypeCountsToo() {
        RefreshResult r = run(settings(WhereUsedMode.PUBLISHED, ProjectSettings.defaultsFor("acme")));
        assertTrue(usage(r, "acme").contains("acme:content/text"), usage(r, "acme"));
    }

    @Test
    void theAllModeCountsEveryPage() {
        RefreshResult r = run(settings(WhereUsedMode.ALL, ProjectSettings.defaultsFor("acme")));
        assertTrue(library(r).contains("\"usageCount\":2"), "hero is on home and draft");
    }

    @Test
    void aFailedProjectKeepsThePreviousSnapshotButTheOthersAreStillReported() {
        RefreshResult r = run(settings(WhereUsedMode.PUBLISHED, ProjectSettings.defaultsFor("acme"), ProjectSettings.defaultsFor("beta")));
        assertNull(r.files, "nothing is written when a project failed");
        assertTrue(r.anyFailed());
        assertEquals(ProjectStatus.State.OK, r.projects.get(0).state);
        assertEquals(ProjectStatus.State.FAILED, r.projects.get(1).state);
        assertTrue(r.projects.get(1).message.contains("/apps/beta/components"), r.projects.get(1).message);
        assertEquals(2, r.components, "acme was still scanned");
    }

    @Test
    void aProjectWithoutComponentsIsEmptyNotFailedAndTheSnapshotSaysSo() {
        context.create().resource("/apps/quiet/components/content/secret", "jcr:primaryType", "cq:Component", "componentGroup", ".hidden");
        RefreshResult r = run(settings(WhereUsedMode.PUBLISHED, ProjectSettings.defaultsFor("quiet")));
        assertNotNull(r.files);
        assertEquals(ProjectStatus.State.EMPTY, r.projects.get(0).state);
        assertTrue(library(r).contains("\"state\":\"empty\""));
    }

    @Test
    void severalPageRootsAreAllQueried() {
        context.create().page("/content/acme-eu/home", "/conf/acme/settings/wcm/templates/x");
        ProjectSettings p = new ProjectSettings("acme", Arrays.asList("/content/acme", "/content/acme-eu"),
                Collections.singletonList("/content/dam/acme"), Collections.singletonList("/conf/acme"));
        run(settings(WhereUsedMode.PUBLISHED, p));
        assertEquals(2, statements.size(), "one query per component");
        assertTrue(statements.get(0).contains("ISDESCENDANTNODE(s, '/content/acme') OR ISDESCENDANTNODE(s, '/content/acme-eu')"), statements.get(0));
    }

    @Test
    void aMissingPageFolderIsAWarningNotAFailureAndNoQueryRunsForIt() {
        ProjectSettings p = new ProjectSettings("acme", Collections.singletonList("/content/nowhere"),
                Collections.singletonList("/content/dam/acme"), Collections.singletonList("/conf/acme"));
        RefreshResult r = run(settings(WhereUsedMode.PUBLISHED, p));
        assertNotNull(r.files);
        assertEquals(1, r.warnings.size());
        assertTrue(r.warnings.get(0).contains("/content/nowhere"));
        assertTrue(statements.isEmpty());
        assertTrue(library(r).contains("\"usageCount\":0"));
    }

    private static InventorySettings options(boolean hideHelpers, List<String> hiddenComponents, List<String> hiddenSuperTypes, Set<DetailSection> sections) {
        return new InventorySettings(1, "Library", "Desc", "/content/dept-addons", "component-library",
                Arrays.asList(ProjectSettings.defaultsFor("acme")), ScheduleSettings.OFF, false, Collections.<String>emptyList(),
                WhereUsedMode.PUBLISHED, 100, 60, hideHelpers, hiddenComponents, hiddenSuperTypes, sections);
    }

    private RefreshResult runWith(InventorySettings s) {
        return RefreshRun.run(context.resourceResolver(), null, s, ScanConfig.from(s), TestAem.unlimited(), NOW, "0.1.0");
    }

    @Test
    void onlyTheConfiguredProjectFolderIsReadNotOtherComponentsOfTheInstance() {
        context.create().resource("/apps/other/components/content/banner", "jcr:primaryType", "cq:Component", "componentGroup", "G");
        context.create().resource("/libs/core/wcm/components/title", "jcr:primaryType", "cq:Component", "componentGroup", "Core");
        RefreshResult r = run(settings(WhereUsedMode.PUBLISHED, ProjectSettings.defaultsFor("acme")));
        assertEquals(2, r.components);
        assertFalse(library(r).contains("banner") || library(r).contains("title\":\"title"), library(r));
    }

    @Test
    void helperComponentsAreLeftOutAndSwitchingThatOffBringsThemBack() {
        context.create().resource("/apps/acme/components/structure/container", "jcr:primaryType", "cq:Component", "componentGroup", "G");
        context.create().resource("/apps/acme/components/structure/section", "jcr:primaryType", "cq:Component", "componentGroup", "G");
        Set<DetailSection> all = EnumSet.allOf(DetailSection.class);
        assertEquals(3, runWith(options(true, Collections.<String>emptyList(), Collections.<String>emptyList(), all)).components, "section is not a built-in helper");
        assertEquals(2, runWith(options(true, Arrays.asList("section"), Collections.<String>emptyList(), all)).components, "container and section are left out");
        assertEquals(4, runWith(options(false, Collections.<String>emptyList(), Collections.<String>emptyList(), all)).components);
    }

    @Test
    void aHiddenComponentIsLeftOutEvenThoughPagesUseIt() {
        context.create().resource("/apps/acme/components/content/legacy", "jcr:primaryType", "cq:Component", "componentGroup", ".hidden");
        context.create().resource("/content/acme/home/jcr:content/root/h", "sling:resourceType", "acme/components/content/legacy");
        RefreshResult r = run(settings(WhereUsedMode.ALL, ProjectSettings.defaultsFor("acme")));
        assertEquals(2, r.components);
        assertFalse(library(r).contains("legacy"), library(r));
    }

    @Test
    void aComponentWithoutAGroupIsShownUnderOthers() {
        context.create().resource("/apps/acme/components/content/plain", "jcr:primaryType", "cq:Component");
        RefreshResult r = run(settings(WhereUsedMode.PUBLISHED, ProjectSettings.defaultsFor("acme")));
        assertEquals(3, r.components);
        assertTrue(library(r).contains("\"group\":\"Others\""), library(r));
    }

    @Test
    void theChosenSectionsAreWrittenIntoTheLibrary() {
        RefreshResult r = runWith(options(true, Collections.<String>emptyList(), Collections.<String>emptyList(), EnumSet.of(DetailSection.BUSINESS, DetailSection.TECH)));
        assertTrue(library(r).contains("\"detailSections\":[\"business\",\"tech\"]"), library(r));
    }

    @Test
    void theSameSettingsAndRepositoryGiveByteIdenticalFiles() {
        InventorySettings s = settings(WhereUsedMode.PUBLISHED, ProjectSettings.defaultsFor("acme"));
        RefreshResult a = run(s);
        RefreshResult b = run(s);
        assertEquals(library(a), library(b));
        assertEquals(a.files.usageFiles().keySet(), b.files.usageFiles().keySet());
    }

    @Test
    void savingAgainWithoutChangesDoesNotChangeTheSettingsHash() {
        InventorySettings s = settings(WhereUsedMode.PUBLISHED, ProjectSettings.defaultsFor("acme"));
        InventorySettings again = new InventorySettings(s.version + 7, s.title, s.description, s.pageParentPath, s.pageName, s.projects,
                s.schedule, s.publishEnabled, s.excludedGroups, s.whereUsed, s.pageCap, s.maxRunMinutes);
        assertEquals(RefreshRun.settingsHash(s), RefreshRun.settingsHash(again));
        assertFalse(RefreshRun.settingsHash(s).equals(RefreshRun.settingsHash(settings(WhereUsedMode.PUBLISHED, ProjectSettings.defaultsFor("beta")))));
    }

    @Test
    void aStoppedRunWritesNothing() {
        final RunBudget b = TestAem.unlimited();
        b.cancel();
        final InventorySettings s = settings(WhereUsedMode.PUBLISHED, ProjectSettings.defaultsFor("acme"));
        assertThrows(RunBudget.Aborted.class, new Executable() {
            @Override
            public void execute() {
                RefreshRun.run(context.resourceResolver(), null, s, ScanConfig.defaults(), b, NOW, "0.1.0");
            }
        });
    }

    @Test
    void theStopSignalIsHonouredWhileQueryResultsAreRead() {
        for (int i = 0; i < 2000; i++) {
            context.create().resource("/content/acme/home/jcr:content/root/n" + i, "sling:resourceType", "acme/components/content/hero");
        }
        java.util.List<String> many = new java.util.ArrayList<String>();
        for (int i = 0; i < 2000; i++) {
            many.add("/content/acme/home/jcr:content/root/n" + i);
        }
        hits.put("acme/components/content/hero", many);
        final int[] asked = {0};
        final RunBudget b = TestAem.unlimited().stopWhen(() -> ++asked[0] > 2);
        final InventorySettings s = settings(WhereUsedMode.PUBLISHED, ProjectSettings.defaultsFor("acme"));
        RunBudget.Aborted a = assertThrows(RunBudget.Aborted.class, new Executable() {
            @Override
            public void execute() {
                RefreshRun.run(context.resourceResolver(), null, s, ScanConfig.defaults(), b, NOW, "0.1.0");
            }
        });
        assertEquals(RunBudget.Reason.CANCELLED, a.reason());
    }
}
