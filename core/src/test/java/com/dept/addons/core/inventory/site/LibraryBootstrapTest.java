package com.dept.addons.core.inventory.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.inventory.snapshot.Json;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LibraryBootstrapTest {

    private static SnapshotData.Row row(String project, String name, String title) {
        SnapshotData.Row r = new SnapshotData.Row();
        r.project = project;
        r.name = name;
        r.key = project + ":" + name;
        r.resourceType = project + "/components/" + name;
        r.title = title;
        r.description = "About " + title;
        r.group = "Content";
        r.category = "Content";
        r.categoryKey = "content";
        r.subCategory = "Content";
        r.owner = "web";
        r.status = "active";
        r.qualityScore = 80;
        r.qualityGrade = "B";
        r.usageCount = 3;
        r.documented = true;
        r.hasDialog = true;
        r.createdAt = 1L;
        r.updatedAt = 2L;
        return r;
    }

    private static SnapshotData data(SnapshotData.Row... rows) {
        SnapshotData.Manifest m = new SnapshotData.Manifest();
        m.generatedAt = "2026-11-22T10:00:00Z";
        m.library.whereUsed = "published";
        java.util.Set<String> projects = new java.util.LinkedHashSet<String>();
        for (SnapshotData.Row r : rows) {
            projects.add(r.project);
        }
        for (String p : projects) {
            SnapshotData.ProjectState ps = new SnapshotData.ProjectState();
            ps.name = p;
            ps.assetRoot = "/content/dam/" + p + "/catalog";
            m.projects.add(ps);
        }
        java.util.Map<String, SnapshotData.Detail> details = new java.util.HashMap<String, SnapshotData.Detail>();
        for (SnapshotData.Row r : rows) {
            SnapshotData.Detail d = new SnapshotData.Detail();
            d.version = "1.0";
            d.tags = Arrays.asList("t");
            SnapshotData.Field f = new SnapshotData.Field();
            f.name = "./title";
            f.label = "Title";
            f.type = "x/textfield";
            f.required = true;
            SnapshotData.Field dup = new SnapshotData.Field();
            dup.name = "./title";
            d.dialog = Arrays.asList(f, dup);
            details.put(r.key, d);
        }
        return new SnapshotData(m, Arrays.asList(rows), details);
    }

    private static final class FakeAssets implements AssetSource {
        int imageLookups;
        int readmeLookups;

        @Override
        public Images images(SnapshotData.ProjectState project, String name) {
            imageLookups++;
            List<Layout> l = new ArrayList<Layout>();
            l.add(new Layout("desktop.png", project.assetRoot + "/" + name + "/desktop.png", "desktop", false));
            l.add(new Layout("alpha.png", project.assetRoot + "/" + name + "/alpha.png", null, true));
            return new Images(project.assetRoot + "/" + name + "/thumbnail.png", l);
        }

        @Override
        public Readme readme(SnapshotData.ProjectState project, String name) {
            readmeLookups++;
            return new Readme("# Hello", true);
        }
    }

    private static SnapshotData.Usage usage(String... paths) {
        SnapshotData.Usage u = new SnapshotData.Usage();
        u.total = paths.length;
        for (String p : paths) {
            SnapshotData.PageUse pu = new SnapshotData.PageUse();
            pu.path = p;
            pu.title = "T " + p;
            u.pages.add(pu);
        }
        return u;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> comp(Map<String, Object> boot, int i) {
        return (Map<String, Object>) ((List<Object>) boot.get("components")).get(i);
    }

    @Test
    void theListingCarriesTheExtensionsFieldsAndNoDetailOnlyData() {
        FakeAssets assets = new FakeAssets();
        Map<String, Object> boot = LibraryBootstrap.build(data(row("acme", "content/hero", "Hero")), assets, r -> usage("/content/acme/en"), null, false);
        Map<String, Object> c = comp(boot, 0);
        assertEquals("acme/content/hero", c.get("name"));
        assertEquals("Hero", c.get("title"));
        assertEquals("Content", c.get("category"));
        assertEquals("content", c.get("categoryKey"));
        assertEquals("acme/components/content/hero", c.get("resourceType"));
        assertEquals(3, c.get("usageCount"));
        assertEquals("README.md", c.get("readmePath"), "the listing's Documented count");
        assertEquals("/content/dam/acme/catalog/content/hero/thumbnail.png", c.get("thumbnailPath"));
        assertEquals(2, c.get("layoutCount"));
        assertFalse(c.containsKey("layouts"));
        assertFalse(c.containsKey("usages"));
        assertFalse(c.containsKey("readmeText"));
        assertEquals(0, assets.readmeLookups, "no README is read for the listing");
        assertEquals(1, boot.get("total"));
        assertEquals(false, boot.get("author"));
    }

    @Test
    void theSelectedComponentCarriesItsPagesGalleryAndReadme() {
        Map<String, Object> boot = LibraryBootstrap.build(data(row("acme", "content/hero", "Hero"), row("acme", "content/text", "Text")), new FakeAssets(),
                r -> usage("/content/acme/en", "/content/acme/de"), "acme/content/hero", true);
        Map<String, Object> hero = comp(boot, 0);
        Map<String, Object> text = comp(boot, 1);
        assertTrue(hero.containsKey("usages") && hero.containsKey("layouts") && hero.containsKey("readmeText"));
        assertEquals("# Hello", hero.get("readmeText"));
        assertEquals(Boolean.TRUE, hero.get("readmeUnpublished"));
        assertEquals(2, ((List<?>) hero.get("usages")).size());
        List<?> layouts = (List<?>) hero.get("layouts");
        assertEquals(2, layouts.size());
        assertEquals("desktop", ((Map<?, ?>) layouts.get(0)).get("type"));
        assertEquals(Boolean.TRUE, ((Map<?, ?>) layouts.get(1)).get("unpublished"));
        assertFalse(text.containsKey("usages"), "only the selected component");
        assertEquals(true, boot.get("author"));
    }

    @Test
    void anUnknownSuffixSelectsNothing() {
        Map<String, Object> boot = LibraryBootstrap.build(data(row("acme", "content/hero", "Hero")), new FakeAssets(), r -> usage("/x"), "acme/nope", false);
        assertFalse(comp(boot, 0).containsKey("usages"));
    }

    @Test
    void sameFolderInTwoProjectsGivesTwoComponentsWithProjectCategories() {
        Map<String, Object> boot = LibraryBootstrap.build(data(row("acme", "content/hero", "Hero"), row("beta", "content/hero", "Hero")), new FakeAssets(),
                r -> usage(), null, false);
        assertEquals("acme/content/hero", comp(boot, 0).get("name"));
        assertEquals("beta/content/hero", comp(boot, 1).get("name"));
        assertEquals("acme – Content", comp(boot, 0).get("category"));
        Map<?, ?> categories = (Map<?, ?>) boot.get("categories");
        assertEquals(1, categories.get("acme – Content"));
        assertEquals(1, categories.get("beta – Content"));
    }

    @Test
    void aSingleProjectKeepsThePlainCategory() {
        Map<String, Object> boot = LibraryBootstrap.build(data(row("acme", "content/hero", "Hero"), row("acme", "content/text", "Text")), new FakeAssets(),
                r -> usage(), null, false);
        assertEquals(2, ((Map<?, ?>) boot.get("categories")).get("Content"));
    }

    @Test
    void dialogFieldsAreDeduplicatedAndNamedAsTheScriptExpects() {
        Map<String, Object> boot = LibraryBootstrap.build(data(row("acme", "content/hero", "Hero")), new FakeAssets(), r -> usage(), null, false);
        List<?> fields = (List<?>) comp(boot, 0).get("dialogFields");
        assertEquals(1, fields.size());
        Map<?, ?> f = (Map<?, ?>) fields.get(0);
        assertEquals("./title", f.get("name"));
        assertEquals("x/textfield", f.get("resourceType"));
        assertEquals(Boolean.TRUE, f.get("required"));
    }

    @Test
    void averageQualityAndGenerationTime() {
        SnapshotData.Row a = row("acme", "a", "A");
        a.qualityScore = 100;
        SnapshotData.Row b = row("acme", "b", "B");
        b.qualityScore = 51;
        Map<String, Object> boot = LibraryBootstrap.build(data(a, b), new FakeAssets(), r -> usage(), null, false);
        assertEquals(76, boot.get("averageQualityScore"));
        assertEquals(1_795_341_600_000L, boot.get("generatedAt"));
        assertEquals(0L, LibraryBootstrap.parseMillis("not a date"));
        assertEquals(0L, LibraryBootstrap.parseMillis(null));
    }

    @Test
    void anEmptySnapshotIsAnEmptyLibraryNotAnError() {
        Map<String, Object> boot = LibraryBootstrap.build(data(), new FakeAssets(), r -> usage(), null, false);
        assertEquals(0, boot.get("total"));
        assertEquals(0, ((List<?>) boot.get("components")).size());
        assertNull(boot.get("problem"));
    }

    @Test
    void theProblemBlockCarriesTheReason() {
        Map<String, Object> boot = LibraryBootstrap.problem("not generated");
        assertEquals("not generated", boot.get("problem"));
        assertEquals(0, ((List<?>) boot.get("components")).size());
    }

    @Test
    void textInTheDataCannotEndTheScriptBlockItSitsIn() {
        SnapshotData.Row r = row("acme", "content/hero", "</script><img src=x onerror=alert(1)>");
        r.description = "a & b <b>";
        String json = Json.write(LibraryBootstrap.build(data(r), new FakeAssets(), x -> usage(), null, false));
        assertFalse(json.contains("</script>"), json);
        assertFalse(json.contains("<img"), json);
        assertEquals(Collections.emptyList(), new ArrayList<String>(), "no raw angle brackets: " + json.replaceAll("[^<>]", ""));
        assertEquals("", json.replaceAll("[^<>]", ""));
    }
}
