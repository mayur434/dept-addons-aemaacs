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

    private static SnapshotData.Component row(String project, String name, String title) {
        SnapshotData.Component r = new SnapshotData.Component();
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
        r.superType = "core/wcm/components/teaser/v2/teaser";
        r.version = "1.0";
        r.tags = Arrays.asList("t");
        SnapshotData.Field f = new SnapshotData.Field();
        f.name = "./title";
        f.label = "Title";
        f.type = "x/textfield";
        f.required = true;
        SnapshotData.Field dup = new SnapshotData.Field();
        dup.name = "./title";
        r.dialog = Arrays.asList(f, dup);
        return r;
    }

    private static SnapshotData data(SnapshotData.Component... rows) {
        return data(null, rows);
    }

    /** @param sections the library's detail sections, or null to leave the default (all three) */
    private static SnapshotData data(List<String> sections, SnapshotData.Component... rows) {
        SnapshotData.Document m = new SnapshotData.Document();
        m.generatedAt = "2026-11-22T10:00:00Z";
        m.library.whereUsed = "published";
        if (sections != null) {
            m.library.detailSections = sections;
        }
        java.util.Set<String> projects = new java.util.LinkedHashSet<String>();
        for (SnapshotData.Component r : rows) {
            projects.add(r.project);
        }
        for (String p : projects) {
            SnapshotData.ProjectState ps = new SnapshotData.ProjectState();
            ps.name = p;
            ps.assetRoot = "/content/dam/" + p + "/catalog";
            m.projects.add(ps);
        }
        m.components = new ArrayList<SnapshotData.Component>(Arrays.asList(rows));
        return new SnapshotData(m);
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
    void theDataNamesTheSectionsOfTheDetailPageAllThreeByDefault() {
        Map<String, Object> boot = LibraryBootstrap.build(data(row("acme", "content/hero", "Hero")), new FakeAssets(), r -> usage("/x"), "acme/content/hero", false);
        assertEquals(Arrays.asList("business", "authors", "tech"), boot.get("sections"));
        Map<String, Object> c = comp(boot, 0);
        assertEquals("acme/components/content/hero", c.get("resourceType"));
        assertEquals("core/wcm/components/teaser/v2/teaser", c.get("superType"));
        assertEquals(1, ((List<?>) c.get("dialogFields")).size());
        assertEquals(1, ((List<?>) c.get("usages")).size());
    }

    @Test
    void aSectionThatIsSwitchedOffLeavesItsDataOutOfThePage() {
        Map<String, Object> noTech = LibraryBootstrap.build(data(Arrays.asList("business", "authors"), row("acme", "content/hero", "Hero")), new FakeAssets(),
                r -> usage("/x"), "acme/content/hero", false);
        assertEquals(Arrays.asList("business", "authors"), noTech.get("sections"));
        assertEquals("", comp(noTech, 0).get("resourceType"));
        assertEquals("", comp(noTech, 0).get("superType"));
        assertEquals(1, ((List<?>) comp(noTech, 0).get("dialogFields")).size());

        Map<String, Object> noAuthors = LibraryBootstrap.build(data(Arrays.asList("business", "tech"), row("acme", "content/hero", "Hero")), new FakeAssets(),
                r -> usage("/x"), "acme/content/hero", false);
        assertEquals(0, ((List<?>) comp(noAuthors, 0).get("dialogFields")).size());
        assertEquals("acme/components/content/hero", comp(noAuthors, 0).get("resourceType"));

        Map<String, Object> noBusiness = LibraryBootstrap.build(data(Arrays.asList("tech"), row("acme", "content/hero", "Hero")), new FakeAssets(),
                r -> usage("/x"), "acme/content/hero", false);
        assertEquals(0, ((List<?>) comp(noBusiness, 0).get("usages")).size(), "the page list is part of the business section");
        assertEquals(3, comp(noBusiness, 0).get("usageCount"), "the count stays: the listing sorts and filters by it");
    }

    @Test
    void sectionsAreListedInAFixedOrderAndUnknownNamesAreIgnored() {
        Map<String, Object> boot = LibraryBootstrap.build(data(Arrays.asList("tech", "nonsense", "business"), row("acme", "content/hero", "Hero")), new FakeAssets(),
                r -> usage(), null, false);
        assertEquals(Arrays.asList("business", "tech"), boot.get("sections"));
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
        SnapshotData.Component a = row("acme", "a", "A");
        a.qualityScore = 100;
        SnapshotData.Component b = row("acme", "b", "B");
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
        SnapshotData.Component r = row("acme", "content/hero", "</script><img src=x onerror=alert(1)>");
        r.description = "a & b <b>";
        String json = Json.write(LibraryBootstrap.build(data(r), new FakeAssets(), x -> usage(), null, false));
        assertFalse(json.contains("</script>"), json);
        assertFalse(json.contains("<img"), json);
        assertEquals(Collections.emptyList(), new ArrayList<String>(), "no raw angle brackets: " + json.replaceAll("[^<>]", ""));
        assertEquals("", json.replaceAll("[^<>]", ""));
    }
}
