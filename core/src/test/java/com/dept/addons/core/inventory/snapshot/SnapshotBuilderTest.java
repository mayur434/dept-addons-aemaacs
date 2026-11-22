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
import org.junit.jupiter.api.function.Executable;

class SnapshotBuilderTest {

    private static final Instant T = Instant.parse("2026-11-22T10:00:00.789Z");

    private static ComponentEntry.Builder base(String project, String name, String title) {
        return ComponentEntry.builder(project, name, project + "/components/" + name)
                .title(title).description("Shows " + title).group("Content").category("content", "Content").subCategory("Content")
                .dialog(true, false, false, false, Arrays.asList(new DialogField("./title", "Title", "textfield", true),
                        new DialogField("./text", "Text", "richtext", false)))
                .governance("web-team", "active", "1.0.0", Arrays.asList("hero", "marketing"))
                .dates(1_700_000_000_000L, 1_760_000_000_000L)
                .quality(true, 90, "A", Collections.<String>emptyList())
                .usage(2, Arrays.asList(new PageRef("/content/" + project + "/en", "Home"), new PageRef("/content/" + project + "/en/a", "A")));
    }

    private static ComponentEntry comp(String project, String name, String title) {
        return base(project, name, title).build();
    }

    private static SnapshotInput input(List<ComponentEntry> comps) {
        return new SnapshotInput(T, "0.1.0", "aemaacs", "Acme Library", "All components", "published", "abc123",
                Collections.singletonList(new ProjectStatus("acme", comps.isEmpty() ? ProjectStatus.State.EMPTY : ProjectStatus.State.OK,
                        comps.size(), "", "/content/dam/acme/catalog")), comps);
    }

    private static String text(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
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

    @Test
    void sameInputGivesIdenticalBytesAndNamesWhateverTheOrder() {
        List<ComponentEntry> a = Arrays.asList(comp("acme", "content/a", "A"), comp("acme", "content/b", "B"));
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
        SnapshotFiles x = SnapshotBuilder.build(input(Collections.singletonList(comp("acme", "content/a", "A"))));
        SnapshotFiles y = SnapshotBuilder.build(input(Collections.singletonList(comp("acme", "content/a", "A2"))));
        assertNotEquals(x.dataFiles().keySet(), y.dataFiles().keySet());
    }

    @Test
    void manifestNamesEveryFileAndOnlyThoseFilesAndTheAssetRoot() {
        SnapshotFiles f = SnapshotBuilder.build(input(Arrays.asList(comp("acme", "content/a", "A"))));
        String m = text(f.manifest());
        assertTrue(m.contains("\"schemaVersion\":\"1.0\""), m);
        assertTrue(m.contains("\"generatedAt\":\"2026-11-22T10:00:00Z\""), m);
        assertTrue(m.contains("\"assetRoot\":\"/content/dam/acme/catalog\""), m);
        assertEquals(3, f.dataFiles().size(), f.dataFiles().keySet().toString()); // catalog, one detail shard, one usage
        for (String name : f.dataFiles().keySet()) {
            assertTrue(m.contains("\"" + name + "\""), name + " is not in the manifest: " + m);
            assertTrue(Pattern.matches("(catalog|detail-\\d\\d|usage-[A-Za-z0-9_-]+)\\.[0-9a-f]{16}\\.json", name), name);
        }
    }

    @Test
    void theCatalogRowCarriesWhatTheListingNeeds() {
        SnapshotFiles f = SnapshotBuilder.build(input(Arrays.asList(comp("acme", "content/hero", "Hero"))));
        String catalog = text(f.dataFiles().get(onlyName(f, "catalog.")));
        for (String expected : new String[] {"\"key\":\"acme:content/hero\"", "\"name\":\"content/hero\"", "\"title\":\"Hero\"",
            "\"category\":\"Content\"", "\"categoryKey\":\"content\"", "\"subCategory\":\"Content\"", "\"owner\":\"web-team\"",
            "\"status\":\"active\"", "\"qualityGrade\":\"A\"", "\"usageCount\":2", "\"hasDialog\":true", "\"documented\":true"}) {
            assertTrue(catalog.contains(expected), expected + " missing from " + catalog);
        }
    }

    @Test
    void anOverlayAndItsOriginalSpellTheSameResourceType() {
        ComponentEntry e = ComponentEntry.builder("acme", "content/a", "/apps/acme/components/content/a").superType("/libs/core/wcm/components/teaser/v2/teaser").build();
        SnapshotFiles f = SnapshotBuilder.build(input(Arrays.asList(e)));
        String catalog = text(f.dataFiles().get(onlyName(f, "catalog.")));
        assertTrue(catalog.contains("\"resourceType\":\"acme/components/content/a\""), catalog);
        assertTrue(catalog.contains("\"superType\":\"core/wcm/components/teaser/v2/teaser\""), catalog);
        assertFalse(catalog.contains("/apps/") || catalog.contains("/libs/"), catalog);
    }

    @Test
    void sameNameInTwoProjectsStaysTwoComponents() {
        SnapshotFiles f = SnapshotBuilder.build(input(Arrays.asList(comp("acme", "content/teaser", "Teaser"), comp("beta", "content/teaser", "Teaser"))));
        String catalog = text(f.dataFiles().get(onlyName(f, "catalog.")));
        assertTrue(catalog.contains("acme:content/teaser"), catalog);
        assertTrue(catalog.contains("beta:content/teaser"), catalog);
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
        List<DialogField> fields = new ArrayList<DialogField>();
        for (int i = 0; i < 40; i++) {
            fields.add(new DialogField("./field" + i, "A rather long label for field number " + i, "granite/ui/components/coral/foundation/form/textfield", i % 2 == 0));
        }
        for (int i = 0; i < 300; i++) {
            many.add(base("acme", "content/c" + i, "C" + i).dialog(true, false, false, false, fields).build());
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
        ComponentEntry c = base("acme", "content/a", "Hero from /apps/acme/components/a")
                .description("Edit /apps/acme/components/a/_cq_dialog or ask /home/users/x/alice")
                .superType("/libs/core/wcm/components/teaser/v2/teaser")
                .dialog(true, true, false, false, Collections.singletonList(new DialogField("./title", "Title at /conf/acme/x", "textfield", true)))
                .build();
        SnapshotInput in = new SnapshotInput(T, "0.1.0", "aemaacs", "Lib /apps/x", "d", "published", "h",
                Collections.singletonList(new ProjectStatus("acme", ProjectStatus.State.FAILED, 0, "Cannot read /apps/acme/x as /home/users/s/svc", "/content/dam/acme/catalog")),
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
        assertTrue(all.get(0).contains("[path]"));
    }

    @Test
    void dialogDefaultValuesAndImagePathsHaveNoPlaceToLive() {
        for (java.lang.reflect.Field f : ComponentEntry.class.getFields()) {
            String n = f.getName().toLowerCase();
            assertFalse(n.contains("thumbnail") || n.contains("readme") || n.contains("image") || n.contains("default") || n.equals("path"), f.getName());
        }
        for (java.lang.reflect.Field f : DialogField.class.getFields()) {
            assertFalse(f.getName().toLowerCase().contains("default"), f.getName());
        }
    }

    @Test
    void pageReferencesAndTheAssetRootAreRestricted() {
        for (final PageRef p : new PageRef[] {new PageRef("/apps/x", "t"), new PageRef("/content/dam/x/a.png", "t"),
            new PageRef("/content/../apps", "t"), new PageRef(null, "t")}) {
            final ComponentEntry c = base("acme", "content/a", "A").usage(1, Collections.singletonList(p)).build();
            assertThrows(IllegalArgumentException.class, new Executable() {
                @Override
                public void execute() {
                    SnapshotBuilder.build(input(Collections.singletonList(c)));
                }
            }, String.valueOf(p.path));
        }
        for (final String root : new String[] {"/apps/acme", "/content/acme", "/content/dam/../x", null}) {
            assertThrows(IllegalArgumentException.class, new Executable() {
                @Override
                public void execute() {
                    SnapshotBuilder.build(new SnapshotInput(T, "0.1.0", "aemaacs", "L", "d", "published", "h",
                            Collections.singletonList(new ProjectStatus("acme", ProjectStatus.State.OK, 0, "", root)), new ArrayList<ComponentEntry>()));
                }
            }, String.valueOf(root));
        }
    }
}
