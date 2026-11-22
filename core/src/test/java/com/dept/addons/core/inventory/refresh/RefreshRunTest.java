package com.dept.addons.core.inventory.refresh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.inventory.scan.MemNode;
import com.dept.addons.core.inventory.scan.MemRepo;
import com.dept.addons.core.inventory.scan.RunBudget;
import com.dept.addons.core.inventory.scan.ScanConfig;
import com.dept.addons.core.inventory.settings.InventorySettings;
import com.dept.addons.core.inventory.settings.ProjectSettings;
import com.dept.addons.core.inventory.settings.ScheduleSettings;
import com.dept.addons.core.inventory.settings.WhereUsedMode;
import com.dept.addons.core.inventory.snapshot.ProjectStatus;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class RefreshRunTest {

    private static final Instant NOW = Instant.parse("2026-11-22T10:00:00Z");

    private static RunBudget budget() {
        return new RunBudget(600_000, Long.MAX_VALUE, 0, 0, new java.util.function.LongSupplier() {
            @Override
            public long getAsLong() {
                return System.nanoTime();
            }
        }, new RunBudget.Sleeper() {
            @Override
            public void sleep(long millis) {
            }
        });
    }

    private static MemNode folder(String path) {
        return new MemNode(path, "nt:folder");
    }

    private static MemNode component(String path, String group) {
        return new MemNode(path, "cq:Component").prop("componentGroup", group).prop("jcr:title", path.substring(path.lastIndexOf('/') + 1));
    }

    /**
     * /apps/<app>/components/content/{hero,text} and the pages /content/<app> (the root page), /content/<app>/home
     * (published, hero and text) and /content/<app>/draft (hero).
     */
    private static MemRepo site(String app) {
        MemRepo repo = new MemRepo();
        MemNode comps = folder("/apps/" + app + "/components");
        MemNode content = folder(comps.path() + "/content");
        content.add(component(content.path() + "/hero", "G")).add(component(content.path() + "/text", "G"));
        comps.add(content);
        repo.with(comps);
        MemNode root = new MemNode("/content/" + app, "cq:Page").add(new MemNode("/content/" + app + "/jcr:content", "cq:PageContent"));
        root.add(MemNode.page("/content/" + app + "/home", "Home", "Activate")
                .component("a", app + "/components/content/hero").component("b", "/apps/" + app + "/components/content/text"));
        root.add(MemNode.page("/content/" + app + "/draft", "Draft", null).component("a", app + "/components/content/hero"));
        repo.with(root);
        return repo;
    }

    private static InventorySettings settings(ProjectSettings... projects) {
        return new InventorySettings(1, "Library", "Desc", "/content/dept-addons", "component-library", Arrays.asList(projects),
                ScheduleSettings.OFF, false, Collections.singletonList(".hidden"), WhereUsedMode.PUBLISHED, 100, 60);
    }

    private static RefreshResult run(MemRepo repo, InventorySettings s) {
        return RefreshRun.run(repo, s, ScanConfig.defaults(), budget(), NOW, "0.1.0", "aemaacs");
    }

    private static String file(RefreshResult r, String prefix) {
        for (java.util.Map.Entry<String, byte[]> e : r.files.dataFiles().entrySet()) {
            if (e.getKey().startsWith(prefix)) {
                return new String(e.getValue(), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    @Test
    void aSuccessfulRunProducesTheSnapshotWithPublishedUsage() {
        RefreshResult r = run(site("acme"), settings(ProjectSettings.defaultsFor("acme")));
        assertNotNull(r.files);
        assertEquals(2, r.components);
        assertEquals(3, r.pagesSeen, "the root page, home and draft");
        assertEquals(1, r.pagesCounted, "only the published page counts by default");
        String catalog = file(r, "catalog.");
        assertTrue(catalog.contains("\"key\":\"acme:content/hero\""), catalog);
        assertTrue(catalog.contains("\"usageCount\":1"), catalog);
        String manifest = new String(r.files.manifest(), StandardCharsets.UTF_8);
        assertTrue(manifest.contains("\"state\":\"ok\"") && manifest.contains("\"componentCount\":2"), manifest);
        assertTrue(manifest.contains("\"assetRoot\":\"/content/dam/acme/catalog\""), manifest);
    }

    @Test
    void anAppsPrefixedResourceTypeOnAPageCountsForTheComponent() {
        RefreshResult r = run(site("acme"), settings(ProjectSettings.defaultsFor("acme")));
        String usage = file(r, "usage-acme.");
        assertTrue(usage.contains("acme:content/text"), "the page uses it as /apps/acme/components/content/text: " + usage);
    }

    @Test
    void theAllModeCountsEveryPage() {
        InventorySettings s = settings(ProjectSettings.defaultsFor("acme"));
        InventorySettings all = new InventorySettings(s.version, s.title, s.description, s.pageParentPath, s.pageName, s.projects,
                s.schedule, false, s.excludedGroups, WhereUsedMode.ALL, s.pageCap, s.maxRunMinutes);
        RefreshResult r = run(site("acme"), all);
        assertEquals(3, r.pagesCounted);
        assertTrue(file(r, "catalog.").contains("\"usageCount\":2"), "hero is on home and draft");
    }

    @Test
    void aFailedProjectKeepsThePreviousSnapshotButTheOthersAreStillReported() {
        MemRepo repo = site("acme"); // "beta" has no component folder
        RefreshResult r = run(repo, settings(ProjectSettings.defaultsFor("acme"), ProjectSettings.defaultsFor("beta")));
        assertNull(r.files, "nothing is written when a project failed");
        assertTrue(r.anyFailed());
        assertEquals(2, r.projects.size());
        assertEquals(ProjectStatus.State.OK, r.projects.get(0).state);
        assertEquals(ProjectStatus.State.FAILED, r.projects.get(1).state);
        assertTrue(r.projects.get(1).message.contains("/apps/beta/components"), r.projects.get(1).message);
        assertEquals(2, r.components, "acme was still scanned");
    }

    @Test
    void aProjectWithoutComponentsIsEmptyNotFailedAndTheSnapshotSaysSo() {
        MemRepo repo = new MemRepo().with(folder("/apps/acme/components").add(folder("/apps/acme/components/content")
                .add(component("/apps/acme/components/content/secret", ".hidden"))));
        RefreshResult r = run(repo, settings(ProjectSettings.defaultsFor("acme")));
        assertNotNull(r.files);
        assertEquals(ProjectStatus.State.EMPTY, r.projects.get(0).state);
        assertTrue(new String(r.files.manifest(), StandardCharsets.UTF_8).contains("\"state\":\"empty\""));
    }

    @Test
    void overlappingPageRootsAreWalkedOnce() {
        ProjectSettings a = new ProjectSettings("acme", Arrays.asList("/content/acme", "/content/acme/home"),
                Collections.singletonList("/content/dam/acme"), Collections.singletonList("/conf/acme"));
        RefreshResult r = run(site("acme"), settings(a));
        assertEquals(3, r.pagesSeen, "the inner root is part of the outer one and is not walked again");
        assertTrue(file(r, "catalog.").contains("\"usageCount\":1"));
    }

    @Test
    void aMissingPageFolderIsAWarningNotAFailure() {
        ProjectSettings a = new ProjectSettings("acme", Collections.singletonList("/content/nowhere"),
                Collections.singletonList("/content/dam/acme"), Collections.singletonList("/conf/acme"));
        RefreshResult r = run(site("acme"), settings(a));
        assertNotNull(r.files);
        assertEquals(1, r.warnings.size());
        assertTrue(r.warnings.get(0).contains("/content/nowhere"));
        assertTrue(file(r, "catalog.").contains("\"usageCount\":0"));
    }

    @Test
    void theSameSettingsAndRepositoryGiveByteIdenticalFiles() {
        InventorySettings s = settings(ProjectSettings.defaultsFor("acme"));
        RefreshResult a = run(site("acme"), s);
        RefreshResult b = run(site("acme"), s);
        assertEquals(a.files.dataFiles().keySet(), b.files.dataFiles().keySet());
        assertEquals(new String(a.files.manifest(), StandardCharsets.UTF_8), new String(b.files.manifest(), StandardCharsets.UTF_8));
    }

    @Test
    void savingAgainWithoutChangesDoesNotChangeTheSettingsHash() {
        InventorySettings s = settings(ProjectSettings.defaultsFor("acme"));
        InventorySettings again = new InventorySettings(s.version + 7, s.title, s.description, s.pageParentPath, s.pageName, s.projects,
                s.schedule, s.publishEnabled, s.excludedGroups, s.whereUsed, s.pageCap, s.maxRunMinutes);
        assertEquals(RefreshRun.settingsHash(s), RefreshRun.settingsHash(again));
        assertFalse(RefreshRun.settingsHash(s).equals(RefreshRun.settingsHash(settings(ProjectSettings.defaultsFor("beta")))));
    }

    @Test
    void aStoppedRunWritesNothing() {
        final RunBudget b = budget();
        b.cancel();
        assertThrows(RunBudget.Aborted.class, new Executable() {
            @Override
            public void execute() {
                RefreshRun.run(site("acme"), settings(ProjectSettings.defaultsFor("acme")), ScanConfig.defaults(), b, NOW, "0.1.0", "aemaacs");
            }
        });
    }

    @Test
    void theStopSignalIsHonouredDuringALargeWalk() {
        final MemRepo repo = site("acme");
        MemNode big = new MemNode("/content/big", "cq:Page");
        for (int i = 0; i < 2000; i++) {
            big.add(MemNode.page("/content/big/p" + i, "P", "Activate"));
        }
        repo.with(big);
        ProjectSettings p = new ProjectSettings("acme", Collections.singletonList("/content/big"),
                Collections.singletonList("/content/dam/acme"), Collections.singletonList("/conf/acme"));
        final InventorySettings s = settings(p);
        final int[] asked = {0};
        final RunBudget b = budget().stopWhen(new java.util.function.BooleanSupplier() {
            @Override
            public boolean getAsBoolean() {
                return ++asked[0] > 3;
            }
        });
        RunBudget.Aborted a = assertThrows(RunBudget.Aborted.class, new Executable() {
            @Override
            public void execute() {
                RefreshRun.run(repo, s, ScanConfig.defaults(), b, NOW, "0.1.0", "aemaacs");
            }
        });
        assertEquals(RunBudget.Reason.CANCELLED, a.reason());
        assertEquals(4, asked[0], "asked every few hundred nodes, and stopped at the first yes");
    }
}
