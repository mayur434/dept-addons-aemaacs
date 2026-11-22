package com.dept.addons.core.inventory.scan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.inventory.snapshot.ComponentEntry;
import com.dept.addons.core.inventory.snapshot.DialogField;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class ComponentScannerTest {

    private static final String ROOT = "/apps/acme/components";
    private static final String ASSETS = "/content/dam/acme/catalog";

    private static RunBudget unlimited() {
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
        MemNode c = new MemNode(path, "cq:Component");
        if (group != null) {
            c.prop("componentGroup", group);
        }
        return c;
    }

    private static MemNode dialog(String componentPath, String... fieldNames) {
        MemNode d = new MemNode(componentPath + "/_cq_dialog", "nt:unstructured");
        MemNode items = new MemNode(componentPath + "/_cq_dialog/content", "nt:unstructured");
        d.add(items);
        for (String f : fieldNames) {
            items.add(new MemNode(items.path() + "/" + f.replace("./", ""), "nt:unstructured").prop("name", f)
                    .prop("sling:resourceType", "granite/ui/components/coral/foundation/form/textfield").prop("fieldLabel", "Label " + f));
        }
        return d;
    }

    private static ScanResult scan(MemRepo repo) {
        return ComponentScanner.scan(repo, "acme", ROOT, ASSETS, ScanConfig.defaults(), unlimited());
    }

    private static ComponentEntry byName(ScanResult r, String name) {
        for (ComponentEntry c : r.components) {
            if (c.name.equals(name)) {
                return c;
            }
        }
        return null;
    }

    @Test
    void listsComponentsWithTheExtensionsFieldsAndRules() {
        MemNode hero = component(ROOT + "/content/hero", "Acme Content").prop("jcr:title", "Hero").prop("jcr:description", "Big banner")
                .prop("cq:isContainer", "true").prop("catalogOwner", "web").prop("catalogStatus", "active").prop("catalogVersion", "2.1.0")
                .prop("jcr:created", "1700000000000").prop("jcr:lastModified", "1760000000000").list("catalogTags", "hero", "banner");
        hero.add(dialog(hero.path(), "./title", "./text")).add(new MemNode(hero.path() + "/_cq_editConfig", "cq:EditConfig"));
        MemNode root = folder(ROOT).add(folder(ROOT + "/content").add(hero));
        ScanResult r = scan(new MemRepo().with(root));

        assertTrue(r.rootFound);
        assertEquals(1, r.components.size());
        ComponentEntry c = r.components.get(0);
        assertEquals("content/hero", c.name);
        assertEquals("acme/components/content/hero", c.resourceType);
        assertEquals("Hero", c.title);
        assertEquals("Big banner", c.description);
        assertEquals("Acme Content", c.group);
        assertEquals("content", c.categoryKey);
        assertEquals("Content", c.category);
        assertEquals("Acme Content", c.subCategory);
        assertTrue(c.container);
        assertTrue(c.hasDialog);
        assertFalse(c.dialogInherited);
        assertTrue(c.hasEditConfig);
        assertFalse(c.hasDesignDialog);
        assertEquals(Arrays.asList("./title", "./text"), Arrays.asList(c.dialog.get(0).name, c.dialog.get(1).name));
        assertEquals("Label ./title", c.dialog.get(0).label);
        assertEquals("web", c.owner);
        assertEquals("active", c.status);
        assertEquals("2.1.0", c.version);
        assertEquals(Arrays.asList("hero", "banner"), c.tags);
        assertEquals(1_700_000_000_000L, c.createdAt);
        assertEquals(1_760_000_000_000L, c.updatedAt);
    }

    @Test
    void hiddenIsLeftOutEvenWhenTheListOfExtraGroupsIsEmptyOrNamesOthers() {
        for (java.util.List<String> extra : Arrays.asList(java.util.Collections.<String>emptyList(), Arrays.asList("Internal"))) {
            MemNode root = folder(ROOT).add(folder(ROOT + "/c").add(component(ROOT + "/c/h", ".hidden")).add(component(ROOT + "/c/i", "Internal"))
                    .add(component(ROOT + "/c/ok", "Public")));
            ScanResult r = ComponentScanner.scan(new MemRepo().with(root), "acme", ROOT, ASSETS, ScanConfig.defaults(extra), unlimited());
            assertEquals(extra.isEmpty() ? 2 : 1, r.components.size(), String.valueOf(extra));
            assertEquals(null, byName(r, "c/h"));
        }
    }

    @Test
    void theTitleFallsBackToTheFolderNameAndTheUpdateDateToTheCreationDate() {
        MemNode plain = component(ROOT + "/content/plain", "G").prop("jcr:created", "1700000000000");
        ScanResult r = scan(new MemRepo().with(folder(ROOT).add(folder(ROOT + "/content").add(plain))));
        assertEquals("plain", r.components.get(0).title);
        assertEquals(1_700_000_000_000L, r.components.get(0).updatedAt);
    }

    @Test
    void hiddenAndGrouplessComponentsAreLeftOutAndCounted() {
        MemNode root = folder(ROOT).add(folder(ROOT + "/c")
                .add(component(ROOT + "/c/hidden", ".hidden")).add(component(ROOT + "/c/nogroup", null)).add(component(ROOT + "/c/emptygroup", ""))
                .add(component(ROOT + "/c/shown", "G")));
        ScanResult r = scan(new MemRepo().with(root));
        assertEquals(1, r.components.size());
        assertEquals(3, r.hidden);
    }

    @Test
    void structuralComponentsAreLeftOutByNameAndBySuperType() {
        MemNode root = folder(ROOT).add(folder(ROOT + "/structure")
                .add(component(ROOT + "/structure/container", "G"))
                .add(component(ROOT + "/structure/Responsivegrid", "G"))
                .add(component(ROOT + "/structure/layout", "G").prop("sling:resourceSuperType", "core/wcm/components/container/v1/container"))
                .add(component(ROOT + "/structure/mypage", "G").prop("sling:resourceSuperType", "core/wcm/components/page/v3/page"))
                .add(component(ROOT + "/structure/teaser", "G").prop("sling:resourceSuperType", "core/wcm/components/teaser/v2/teaser")));
        ScanResult r = scan(new MemRepo().with(root));
        assertEquals(1, r.components.size());
        assertEquals("structure/teaser", r.components.get(0).name);
        assertEquals(4, r.structural);
    }

    @Test
    void aProxyInheritsTheDialogOfItsSuperTypeAndSaysSo() {
        MemNode teaser = component(ROOT + "/content/teaser", "G").prop("sling:resourceSuperType", "core/wcm/components/teaser/v2/teaser");
        MemNode core = component("/libs/core/wcm/components/teaser/v2/teaser", "Core");
        core.add(dialog(core.path(), "./jcr:title", "./linkURL"));
        MemRepo repo = new MemRepo().with(folder(ROOT).add(folder(ROOT + "/content").add(teaser))).with(core);
        ComponentEntry c = scan(repo).components.get(0);
        assertTrue(c.hasDialog);
        assertTrue(c.dialogInherited);
        assertEquals(2, c.dialog.size());
    }

    @Test
    void theSuperTypeChainIsFollowedAtMostSixLevels() {
        MemRepo repo = new MemRepo();
        MemNode leaf = component(ROOT + "/content/leaf", "G").prop("sling:resourceSuperType", "chain/c1");
        repo.with(folder(ROOT).add(folder(ROOT + "/content").add(leaf)));
        for (int i = 1; i <= 8; i++) {
            MemNode n = component("/apps/chain/c" + i, "x");
            if (i < 8) {
                n.prop("sling:resourceSuperType", "chain/c" + (i + 1));
            } else {
                n.add(dialog(n.path(), "./deep"));
            }
            repo.with(n);
        }
        assertFalse(scan(repo).components.get(0).hasDialog, "a dialog more than six super types away is not found");
    }

    @Test
    void anAppsAbsoluteSuperTypeAndTheLibsFallbackBothResolve() {
        MemNode a = component(ROOT + "/content/a", "G").prop("sling:resourceSuperType", "/apps/base/components/x");
        MemNode b = component(ROOT + "/content/b", "G").prop("sling:resourceSuperType", "only/in/libs");
        MemNode x = component("/apps/base/components/x", "G");
        x.add(dialog(x.path(), "./one"));
        MemNode libs = component("/libs/only/in/libs", "G");
        libs.add(dialog(libs.path(), "./two"));
        ScanResult r = scan(new MemRepo().with(folder(ROOT).add(folder(ROOT + "/content").add(a).add(b))).with(x).with(libs));
        assertEquals("./one", byName(r, "content/a").dialog.get(0).name);
        assertEquals("./two", byName(r, "content/b").dialog.get(0).name);
    }

    @Test
    void dialogHelperAndHiddenSystemFieldsAreNotOptions() {
        MemNode c = component(ROOT + "/content/c", "G");
        MemNode d = new MemNode(c.path() + "/cq:dialog", "nt:unstructured");
        String[][] fields = {{"./title", "x/textfield"}, {"./title@Delete", "x/hidden"}, {"./title@TypeHint", "x/hidden"},
            {"./sling:resourceType", "x/hidden"}, {"./jcr:primaryType", "x/hidden"}, {"./title", "x/textfield"}, {"notrelative", "x/textfield"},
            {"./text", "x/textarea"}};
        int i = 0;
        for (String[] f : fields) {
            d.add(new MemNode(d.path() + "/f" + (i++), "nt:unstructured").prop("name", f[0]).prop("sling:resourceType", f[1]));
        }
        d.add(new MemNode(d.path() + "/req", "nt:unstructured").prop("name", "./must").prop("required", "true").prop("jcr:title", "Must have"));
        c.add(d);
        ComponentEntry e = scan(new MemRepo().with(folder(ROOT).add(folder(ROOT + "/content").add(c)))).components.get(0);
        assertEquals(Arrays.asList("./title", "./text", "./must"), Arrays.asList(e.dialog.get(0).name, e.dialog.get(1).name, e.dialog.get(2).name));
        DialogField must = e.dialog.get(2);
        assertTrue(must.required);
        assertEquals("Must have", must.label, "jcr:title is the label when there is no fieldLabel");
        assertEquals("title", e.dialog.get(0).label, "the field name is the last-resort label");
    }

    @Test
    void readmeAndThumbnailAreLookedUpInTheDamNotUnderApps() {
        MemNode hero = component(ROOT + "/content/hero", "G");
        MemNode inApps = new MemNode(hero.path() + "/README.md", "nt:file");
        hero.add(inApps).add(new MemNode(hero.path() + "/thumbnail.png", "nt:file"));
        MemNode assets = folder(ASSETS).add(folder(ASSETS + "/content").add(folder(ASSETS + "/content/hero")));
        MemRepo noDam = new MemRepo().with(folder(ROOT).add(folder(ROOT + "/content").add(hero)));
        ComponentEntry before = scan(noDam).components.get(0);
        assertFalse(before.documented, "a README under /apps does not count");
        assertTrue(before.qualityMissing.contains("README documentation"));
        assertTrue(before.qualityMissing.contains("thumbnail"));

        MemNode damHero = (MemNode) assets.child("content").child("hero");
        damHero.add(new MemNode(damHero.path() + "/README.md", "dam:Asset")).add(new MemNode(damHero.path() + "/desktop.png", "dam:Asset"));
        MemRepo withDam = new MemRepo().with(folder(ROOT).add(folder(ROOT + "/content").add(component(ROOT + "/content/hero", "G")))).with(assets);
        ComponentEntry after = scan(withDam).components.get(0);
        assertTrue(after.documented);
        assertFalse(after.qualityMissing.contains("README documentation"));
        assertFalse(after.qualityMissing.contains("thumbnail"), "the first image counts as the thumbnail");
    }

    @Test
    void categoryComesFromTheFirstFolderAndSubCategoryFromTheCuratedPropertyElseTheGroup() {
        MemNode a = component(ROOT + "/brand/content/hero", "Content").prop("catalogSubCategory", "Banners");
        MemNode b = component(ROOT + "/standalone", "Misc");
        MemNode root = folder(ROOT).add(folder(ROOT + "/brand").add(folder(ROOT + "/brand/content").add(a))).add(b);
        ScanConfig cfg = ScanConfig.defaults().withCategoryLabels(new HashMap<String, String>(java.util.Collections.singletonMap("brand", "Brand A")));
        ScanResult r = ComponentScanner.scan(new MemRepo().with(root), "acme", ROOT, ASSETS, cfg, unlimited());
        ComponentEntry hero = byName(r, "brand/content/hero");
        assertEquals("brand", hero.categoryKey);
        assertEquals("Brand A", hero.category);
        assertEquals("Banners", hero.subCategory);
        ComponentEntry standalone = byName(r, "standalone");
        assertEquals("", standalone.categoryKey);
        assertEquals("General", standalone.category);
        assertEquals("Misc", standalone.subCategory);
    }

    @Test
    void unlabelledCategoriesAreCapitalisedAndTheRestIsUntouched() {
        assertEquals("Mysite", ComponentScanner.prettify("mysite"));
        assertEquals("MySite", ComponentScanner.prettify("MySite"));
        assertEquals("General", ComponentScanner.prettify(""));
        assertEquals("General", ComponentScanner.prettify(null));
    }

    @Test
    void theWalkReadsComponentsAndFoldersButNotDialogsClientlibsOrFiles() {
        MemNode hero = component(ROOT + "/content/hero", "G");
        MemNode dlg = dialog(hero.path(), "./a", "./b", "./c");
        MemNode clientlibs = new MemNode(hero.path() + "/clientlibs", "cq:ClientLibraryFolder");
        for (int i = 0; i < 50; i++) {
            clientlibs.add(new MemNode(clientlibs.path() + "/f" + i, "nt:file"));
        }
        hero.add(dlg).add(clientlibs);
        RunBudget b = unlimited();
        ComponentScanner.scan(new MemRepo().with(folder(ROOT).add(folder(ROOT + "/content").add(hero))), "acme", ROOT, ASSETS, ScanConfig.defaults(), b);
        // content folder + hero + the dialog read for its fields; the 50 clientlib files are never visited
        assertTrue(b.visited() < 10, "visited " + b.visited());
    }

    @Test
    void aMissingRootIsReportedNotThrown() {
        ScanResult r = scan(new MemRepo());
        assertFalse(r.rootFound);
        assertEquals(0, r.components.size());
    }

    @Test
    void aStoppedScanStops() {
        MemNode content = folder(ROOT + "/content");
        for (int i = 0; i < 50; i++) {
            content.add(component(ROOT + "/content/c" + i, "G"));
        }
        final MemRepo repo = new MemRepo().with(folder(ROOT).add(content));
        final RunBudget b = unlimited();
        b.cancel();
        assertThrows(RunBudget.Aborted.class, new Executable() {
            @Override
            public void execute() {
                ComponentScanner.scan(repo, "acme", ROOT, ASSETS, ScanConfig.defaults(), b);
            }
        });
    }
}
