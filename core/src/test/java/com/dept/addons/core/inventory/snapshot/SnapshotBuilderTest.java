package com.dept.addons.core.inventory.snapshot;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class SnapshotBuilderTest {

    private static final Instant T = Instant.parse("2026-11-22T10:00:00.789Z");

    private static ComponentEntry comp(String project, String rt, String title) {
        return new ComponentEntry(project, rt, title, "Shows " + title, "Content", "content", Classification.CUSTOM, null, false,
                "/content/dam/" + project + "/thumbs/x.png",
                Arrays.asList(new DialogField("./title", "Title", "textfield", true), new DialogField("./text", "Text", "richtext", false)), 2,
                Arrays.asList(new PageRef("/content/" + project + "/en", "Home"), new PageRef("/content/" + project + "/en/a", "A")));
    }

    private static SnapshotInput input(List<ComponentEntry> comps) {
        return new SnapshotInput(T, "0.1.0", "aemaacs", "Acme Library", "All components", "published", "abc123",
                Collections.singletonList(new ProjectStatus("acme", comps.isEmpty() ? ProjectStatus.State.EMPTY : ProjectStatus.State.OK, comps.size(), "")),
                comps);
    }

    private static String text(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }

    @Test
    void sameInputGivesIdenticalBytesAndNamesWhateverTheOrder() {
        List<ComponentEntry> a = Arrays.asList(comp("acme", "acme/components/a", "A"), comp("acme", "acme/components/b", "B"));
        List<ComponentEntry> b = Arrays.asList(a.get(1), a.get(0));
        SnapshotFiles x = SnapshotBuilder.build(input(a));
        SnapshotFiles y = SnapshotBuilder.build(input(b));
        assertEquals(x.dataFiles().keySet(), y.dataFiles().keySet());
        assertArrayEquals(x.manifest(), y.manifest());
        for (Map.Entry<String, byte[]> e : x.dataFiles().entrySet()) {
            assertArrayEquals(e.getValue(), y.dataFiles().get(e.getKey()), e.getKey());
        }
    }

    @Test
    void aChangeInTheDataChangesTheFileName() {
        SnapshotFiles x = SnapshotBuilder.build(input(Collections.singletonList(comp("acme", "acme/components/a", "A"))));
        SnapshotFiles y = SnapshotBuilder.build(input(Collections.singletonList(comp("acme", "acme/components/a", "A2"))));
        assertNotEquals(x.dataFiles().keySet(), y.dataFiles().keySet());
    }

    @Test
    void manifestNamesEveryFileAndOnlyThoseFiles() {
        SnapshotFiles f = SnapshotBuilder.build(input(Arrays.asList(comp("acme", "acme/components/a", "A"))));
        String m = text(f.manifest());
        assertTrue(m.contains("\"schemaVersion\":\"1.0\""), m);
        assertTrue(m.contains("\"generatedAt\":\"2026-11-22T10:00:00Z\""), m);
        assertEquals(3, f.dataFiles().size(), f.dataFiles().keySet().toString()); // catalog, one detail shard, one usage
        for (String name : f.dataFiles().keySet()) {
            assertTrue(m.contains("\"" + name + "\""), name + " is not in the manifest: " + m);
            assertTrue(Pattern.matches("(catalog|detail-\\d\\d|usage-[A-Za-z0-9_-]+)\\.[0-9a-f]{16}\\.json", name), name);
        }
    }

    @Test
    void overlaysCollapseIntoOneComponent() {
        SnapshotFiles f = SnapshotBuilder.build(input(Arrays.asList(
                comp("acme", "/apps/acme/components/a", "A"), comp("acme", "/libs/acme/components/b", "B"))));
        String catalog = text(f.dataFiles().get(onlyName(f, "catalog.")));
        assertTrue(catalog.contains("\"key\":\"acme:acme/components/a\""), catalog);
        assertTrue(catalog.contains("\"resourceType\":\"acme/components/b\""), catalog);
        assertFalse(catalog.contains("/apps/") || catalog.contains("/libs/"), catalog);
    }

    @Test
    void sameResourceTypeInTwoProjectsStaysTwoComponents() {
        SnapshotFiles f = SnapshotBuilder.build(input(Arrays.asList(
                comp("acme", "core/wcm/components/teaser/v2/teaser", "Teaser"), comp("beta", "core/wcm/components/teaser/v2/teaser", "Teaser"))));
        String catalog = text(f.dataFiles().get(onlyName(f, "catalog.")));
        assertTrue(catalog.contains("acme:core/wcm"), catalog);
        assertTrue(catalog.contains("beta:core/wcm"), catalog);
    }

    @Test
    void anEmptyRunStillProducesAManifestThatSaysEmpty() {
        SnapshotFiles f = SnapshotBuilder.build(input(new ArrayList<ComponentEntry>()));
        String m = text(f.manifest());
        assertTrue(m.contains("\"componentCount\":0"), m);
        assertTrue(m.contains("\"state\":\"empty\""), m);
        assertEquals(1, f.dataFiles().size()); // an empty catalog, nothing else
    }

    @Test
    void largeDetailIsSplitIntoShardsAndEveryComponentPointsAtOne() {
        List<ComponentEntry> many = new ArrayList<ComponentEntry>();
        StringBuilder desc = new StringBuilder();
        for (int i = 0; i < 400; i++) {
            desc.append("lorem ipsum ");
        }
        for (int i = 0; i < 300; i++) {
            ComponentEntry c = comp("acme", "acme/components/c" + i, "C" + i);
            many.add(new ComponentEntry(c.project, c.resourceType, c.title, desc.toString(), c.group, c.category, c.classification, null,
                    false, null, c.dialog, 0, new ArrayList<PageRef>()));
        }
        SnapshotFiles f = SnapshotBuilder.build(input(many));
        int shards = 0;
        for (Map.Entry<String, byte[]> e : f.dataFiles().entrySet()) {
            if (e.getKey().startsWith("detail-")) {
                shards++;
                assertTrue(e.getValue().length < 260_000, e.getKey() + " is " + e.getValue().length + " bytes");
            }
        }
        assertTrue(shards >= 5, "shards: " + shards);
        String catalog = text(f.dataFiles().get(onlyName(f, "catalog.")));
        assertTrue(catalog.contains("\"shard\":" + (shards - 1)), "the last shard is referenced");
        assertFalse(catalog.contains("\"shard\":null"));
    }

    @Test
    void nothingInternalCanReachPublish() {
        ComponentEntry c = new ComponentEntry("acme", "/apps/acme/components/a", "Hero from /apps/acme/components/a",
                "Edit /apps/acme/components/a/_cq_dialog or ask /home/users/x/alice", "Content", "content", Classification.PROXIED_CUSTOMIZED,
                "/libs/core/wcm/components/teaser/v2/teaser", false, null,
                Collections.singletonList(new DialogField("./title", "Title at /conf/acme/x", "textfield", true)), 1,
                Collections.singletonList(new PageRef("/content/acme/en", "Home")));
        SnapshotInput in = new SnapshotInput(T, "0.1.0", "aemaacs", "Lib /apps/x", "d", "published", "h",
                Collections.singletonList(new ProjectStatus("acme", ProjectStatus.State.FAILED, 0, "Cannot read /apps/acme/x as /home/users/s/svc")),
                Collections.singletonList(c));
        SnapshotFiles f = SnapshotBuilder.build(in);
        List<String> all = new ArrayList<String>();
        all.add(text(f.manifest()));
        for (byte[] b : f.dataFiles().values()) {
            all.add(text(b));
        }
        for (String s : all) {
            for (String forbidden : new String[] {"/apps/", "/libs/", "/home/", "/var/", "/conf/", "/etc/", "/oak:index", "rep:", "jcr:"}) {
                assertFalse(s.contains(forbidden), forbidden + " leaked into " + s);
            }
        }
        // the structural information that is allowed is still there
        assertTrue(all.get(0).contains("[path]"));
    }

    @Test
    void pageAndThumbnailPathsAreRestricted() {
        for (final PageRef p : new PageRef[] {new PageRef("/apps/x", "t"), new PageRef("/content/dam/x/a.png", "t"),
            new PageRef("/content/../apps", "t"), new PageRef(null, "t")}) {
            final ComponentEntry c = new ComponentEntry("acme", "acme/a", "A", "", "g", "c", Classification.CUSTOM, null, false, null,
                    new ArrayList<DialogField>(), 1, Collections.singletonList(p));
            assertThrows(IllegalArgumentException.class, new org.junit.jupiter.api.function.Executable() {
                @Override
                public void execute() {
                    SnapshotBuilder.build(input(Collections.singletonList(c)));
                }
            }, String.valueOf(p.path));
        }
        final ComponentEntry badThumb = new ComponentEntry("acme", "acme/a", "A", "", "g", "c", Classification.CUSTOM, null, false,
                "/apps/acme/icon.png", new ArrayList<DialogField>(), 0, new ArrayList<PageRef>());
        assertThrows(IllegalArgumentException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() {
                SnapshotBuilder.build(input(Collections.singletonList(badThumb)));
            }
        });
    }

    private static String onlyName(SnapshotFiles f, String prefix) {
        String found = null;
        for (String n : f.dataFiles().keySet()) {
            if (n.startsWith(prefix)) {
                assertEquals(null, found, "more than one " + prefix);
                found = n;
            }
        }
        return found;
    }
}
