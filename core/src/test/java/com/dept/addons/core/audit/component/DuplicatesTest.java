package com.dept.addons.core.audit.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class DuplicatesTest {

    private static ComponentInfo component(String site, String name, String... files) {
        ComponentInfo c = new ComponentInfo();
        c.site = site;
        c.name = name;
        c.baseName = ComponentTypes.baseName(name);
        c.resourceType = site + "/components/" + name;
        for (String file : files) {
            String[] parts = file.split("=");
            c.fileHashes.put(parts[0], parts[1]);
        }
        return c;
    }

    @Test
    void componentsWithTheSameNameAreComparedFileByFile() {
        List<Duplicate> found = Duplicates.detect(Arrays.asList(
                component("b", "hero", ".content.xml=1", "__NAME__.html=2"),
                component("a", "hero", ".content.xml=1", "__NAME__.html=2")), 50);
        assertEquals(1, found.size());
        Duplicate d = found.get(0);
        assertEquals("a/components/hero", d.componentA);
        assertEquals(100, d.similarity);
        assertEquals("exact", d.kind);
        assertEquals("remove-duplicate", d.recommendation);
        assertEquals("cross-site", d.scope);
    }

    @Test
    void aRenamedCopyIsFoundByItsScriptAndRatedByWhatMatches() {
        List<Duplicate> found = Duplicates.detect(Arrays.asList(
                component("a", "hero", "a=1", "b=2", "c=3", "d=4", "__NAME__.html=5"),
                component("a", "banner", "a=1", "b=2", "c=3", "d=9", "__NAME__.html=5")), 50);
        assertEquals(80, found.get(0).similarity);
        assertEquals("merge", found.get(0).recommendation);
        assertEquals("near", found.get(0).kind);
        assertEquals("same-site", found.get(0).scope);
        assertEquals(Collections.singletonList("d"), found.get(0).differingFiles);
    }

    @Test
    void belowTheThresholdAndUnrelatedPairsAreLeftOut() {
        assertTrue(Duplicates.detect(Arrays.asList(
                component("a", "hero", "a=1", "b=2", "c=3"),
                component("b", "hero", "a=1", "b=8", "c=9"),
                component("b", "other", "a=1", "b=2", "c=3")), 50).isEmpty());
    }

    @Test
    void aComponentAndItsOwnVersionAreOneFamily() {
        assertTrue(Duplicates.detect(Arrays.asList(
                component("a", "hero", "a=1"), component("a", "hero/v2", "a=1")), 50).isEmpty());
    }

    @Test
    void aScriptSharedByVeryManyComponentsSaysNothing() {
        List<ComponentInfo> many = new ArrayList<ComponentInfo>();
        for (int i = 0; i < 26; i++) {
            many.add(component("a", "c" + i, "__NAME__.html=1"));
        }
        assertTrue(Duplicates.detect(many, 50).isEmpty());
    }

    @Test
    void theMoreUsedCopyIsKeptWithTheReferenceEnginesSentences() {
        List<Duplicate> found = Duplicates.detect(Arrays.asList(
                component("a", "hero", "x=1"), component("b", "hero", "x=1")), 50);
        Duplicates.advise(found, java.util.Collections.singletonMap("b/components/hero", Integer.valueOf(7)));
        assertEquals("b/components/hero", found.get(0).canonical);
        assertEquals(0, found.get(0).usageA);
        assertEquals(7, found.get(0).usageB);
        assertEquals("Identical after ignoring site names. Keep b/components/hero (7 vs 0 instance(s)): repoint a/components/hero "
                + "content to it and delete the copy, or move it to a shared component library.", found.get(0).remediation);
        Duplicates.advise(found, null);
        assertEquals("a/components/hero", found.get(0).canonical, "usage unknown: the first of the two");
        assertTrue(found.get(0).remediation.startsWith("Identical after ignoring site names. Keep a/components/hero: repoint"));

        found = Duplicates.detect(Arrays.asList(component("a", "hero", "a=1", "b=2", "c=3", "d=4", "e=5", "f=6", "g=7", "h=8", "i=9",
                "j=0"), component("a", "card/hero", "a=1", "b=2", "c=3", "d=4", "e=5", "f=0", "g=0", "h=0", "i=0", "j=1")), 50);
        Duplicates.advise(found, null);
        assertEquals("Differs in: f, g, h, i, \u2026. Review manually; consolidation is only worthwhile if the differences are "
                + "cosmetic.", found.get(0).remediation);
    }

    @Test
    void oneDifferingFileAmongManyIsNotAnExactCopy() {
        assertEquals(99, Duplicates.percent(399, 400));
        assertEquals(100, Duplicates.percent(400, 400));
        assertEquals(100, Duplicates.percent(0, 0));
        assertEquals(67, Duplicates.percent(2, 3));
    }

    @Test
    void sharedNamesAreListedWithWhatDiffers() {
        List<CrossSiteEntry> entries = Duplicates.acrossSites(Arrays.asList(
                component("a", "hero", "x=1", "y=2"), component("b", "hero", "x=1", "y=3"),
                component("a", "card", "x=1"), component("b", "card", "x=1"), component("c", "card", "x=1"),
                component("a", "alone", "x=1")));
        assertEquals(2, entries.size());
        assertEquals("card", entries.get(0).leafName);
        assertTrue(entries.get(0).identical);
        assertEquals(50, entries.get(1).similarity);
        assertEquals(Collections.singletonList("y"), entries.get(1).differences);
    }

    @Test
    void aFilterNarrowsTheReportButNotTheComparison() {
        ComponentInfo hero = component("a", "hero", "x=1");
        hero.group = "Chosen";
        ComponentAnalysis analysis = ComponentAnalysis.of(
                Arrays.asList(hero, component("b", "hero", "x=1"), component("a", "card", "x=2")),
                Collections.<String>emptyList(), Collections.singletonList("Chosen"), true);
        assertEquals(1, analysis.components.size());
        assertEquals(1, analysis.duplicates.size());
        assertEquals(1, analysis.crossSiteReuse.size());
        assertEquals(Integer.valueOf(1), analysis.counts.get("components"));
        assertEquals(Integer.valueOf(1), analysis.counts.get("exactDuplicates"));
    }

    @Test
    void whenDuplicatesAreNotLookedForNothingIsCounted() {
        ComponentAnalysis analysis = ComponentAnalysis.of(Arrays.asList(component("a", "hero")),
                Collections.<String>emptyList(), Collections.<String>emptyList(), false);
        assertTrue(!analysis.counts.containsKey("exactDuplicates"));
    }
}
