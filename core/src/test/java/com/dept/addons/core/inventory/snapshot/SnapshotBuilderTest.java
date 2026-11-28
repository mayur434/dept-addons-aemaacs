package com.dept.addons.core.inventory.snapshot;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.dept.addons.core.common.component.DialogField;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class SnapshotBuilderTest {

    private static final Instant T = Instant.parse("2026-11-22T10:00:00.789Z");

    private static ComponentEntry.Builder base(String project, String name, String title) {
        return ComponentEntry.builder(project, name, project + "/components/" + name)
                .title(title).description("Shows " + title).group("Content").category("content", "Content").subCategory("Content")
                .dialog(true, false, false, false, Arrays.asList(new DialogField("./title", "Title", "textfield", true),
                        new DialogField("./text", "Text", "richtext", false)))
                .governance("1.0.0", Arrays.asList("hero", "marketing"))
                .dates(1_700_000_000_000L, 1_760_000_000_000L)
                .quality(true, 90, "A", Collections.<String>emptyList())
                .usage(2, Arrays.asList(new PageRef("/content/" + project + "/en", "Home"), new PageRef("/content/" + project + "/en/a", "A")));
    }

    private static ComponentEntry comp(String project, String name, String title) {
        return base(project, name, title).build();
    }

    private static SnapshotInput input(List<ComponentEntry> comps) {
        return new SnapshotInput(T, "0.1.0", "Acme Library", "All components", "published", "abc123",
                Collections.singletonList(new ProjectStatus("acme", comps.isEmpty() ? ProjectStatus.State.EMPTY : ProjectStatus.State.OK,
                        comps.size(), "", "/content/dam/acme/catalog")), comps);
    }

    private static String text(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }

    @Test
    void sameInputGivesIdenticalBytesWhateverTheOrder() {
        List<ComponentEntry> a = Arrays.asList(comp("acme", "content/a", "A"), comp("acme", "content/b", "B"));
        List<ComponentEntry> b = Arrays.asList(a.get(1), a.get(0));
        SnapshotFiles x = SnapshotBuilder.build(input(a));
        SnapshotFiles y = SnapshotBuilder.build(input(b));
        assertArrayEquals(x.library(), y.library());
        assertEquals(x.usageFiles().keySet(), y.usageFiles().keySet());
        for (Map.Entry<String, byte[]> e : x.usageFiles().entrySet()) {
            assertArrayEquals(e.getValue(), y.usageFiles().get(e.getKey()), e.getKey());
        }
    }

    @Test
    void theNamesAreFixedWhateverTheData() {
        SnapshotFiles x = SnapshotBuilder.build(input(Collections.singletonList(comp("acme", "content/a", "A"))));
        SnapshotFiles y = SnapshotBuilder.build(input(Collections.singletonList(comp("acme", "content/a", "A2"))));
        assertEquals(x.usageFiles().keySet(), y.usageFiles().keySet(), "the next run overwrites the same files");
        assertEquals(Collections.singleton("usage-acme.json"), x.usageFiles().keySet());
        assertEquals("library.json", SnapshotFiles.LIBRARY_NAME);
        assertNotEquals(text(x.library()), text(y.library()));
    }

    @Test
    void theLibraryHoldsTheSettingsTheProjectsAndEveryComponentInOneFile() {
        SnapshotFiles f = SnapshotBuilder.build(input(Arrays.asList(comp("acme", "content/a", "A"), comp("acme", "content/b", "B"))));
        String m = text(f.library());
        assertTrue(m.contains("\"schemaVersion\":\"1.2\""), m);
        assertTrue(m.contains("\"generatedAt\":\"2026-11-22T10:00:00Z\""), m);
        assertTrue(m.contains("\"assetRoot\":\"/content/dam/acme/catalog\""), m);
        assertTrue(m.contains("\"componentCount\":2"), m);
        assertTrue(m.contains("\"detailSections\":[\"business\",\"authors\",\"tech\"]"), m);
        assertTrue(m.contains("acme:content/a") && m.contains("acme:content/b"), m);
        assertEquals(1, f.usageFiles().size(), "usage is kept apart, one file per project");
        assertFalse(m.contains("/content/acme/en"), "no page list in the library: " + m);
    }

    @Test
    void theChosenSectionsAreRecordedInTheirFixedOrder() {
        SnapshotInput in = new SnapshotInput(T, "0.1.0", "L", "d", "published", "h",
                Collections.singletonList(new ProjectStatus("acme", ProjectStatus.State.OK, 0, "", "/content/dam/acme/catalog")), new ArrayList<ComponentEntry>(),
                java.util.EnumSet.of(com.dept.addons.core.inventory.settings.DetailSection.TECH, com.dept.addons.core.inventory.settings.DetailSection.BUSINESS));
        assertTrue(text(SnapshotBuilder.build(in).library()).contains("\"detailSections\":[\"business\",\"tech\"]"));
    }

    @Test
    void aComponentCarriesWhatTheListingAndTheDetailPageNeed() {
        SnapshotFiles f = SnapshotBuilder.build(input(Arrays.asList(comp("acme", "content/hero", "Hero"))));
        String library = text(f.library());
        for (String expected : new String[] {"\"key\":\"acme:content/hero\"", "\"name\":\"content/hero\"", "\"title\":\"Hero\"",
            "\"category\":\"Content\"", "\"categoryKey\":\"content\"", "\"subCategory\":\"Content\"",
            "\"qualityGrade\":\"A\"", "\"usageCount\":2", "\"hasDialog\":true", "\"documented\":true",
            "\"version\":\"1.0.0\"", "\"tags\":[\"hero\",\"marketing\"]", "\"name\":\"./title\""}) {
            assertTrue(library.contains(expected), expected + " missing from " + library);
        }
        // the owner and the lifecycle status of a component are not read, stored or shown any more (owner decision 2026-11-28)
        assertFalse(library.contains("\"owner\":"), library);
        assertFalse(library.contains("\"status\":"), library);
    }

    @Test
    void anOverlayAndItsOriginalSpellTheSameResourceType() {
        ComponentEntry e = ComponentEntry.builder("acme", "content/a", "/apps/acme/components/content/a").superType("/libs/core/wcm/components/teaser/v2/teaser").build();
        SnapshotFiles f = SnapshotBuilder.build(input(Arrays.asList(e)));
        String library = text(f.library());
        assertTrue(library.contains("\"resourceType\":\"acme/components/content/a\""), library);
        assertTrue(library.contains("\"superType\":\"core/wcm/components/teaser/v2/teaser\""), library);
        assertFalse(library.contains("/apps/") || library.contains("/libs/"), library);
    }

    @Test
    void sameNameInTwoProjectsStaysTwoComponentsWithOneUsageFileEach() {
        SnapshotFiles f = SnapshotBuilder.build(input(Arrays.asList(comp("acme", "content/teaser", "Teaser"), comp("beta", "content/teaser", "Teaser"))));
        String library = text(f.library());
        assertTrue(library.contains("acme:content/teaser"), library);
        assertTrue(library.contains("beta:content/teaser"), library);
        assertEquals(new java.util.TreeSet<String>(Arrays.asList("usage-acme.json", "usage-beta.json")), new java.util.TreeSet<String>(f.usageFiles().keySet()));
    }

    @Test
    void aProjectNameMapsToItsOwnUsageFileName() {
        assertEquals("usage-acme.json", SnapshotBuilder.usageFileName("acme"));
        assertEquals("usage-a.b-c_d.json", SnapshotBuilder.usageFileName("a.b-c_d"));
        assertNotEquals(SnapshotBuilder.usageFileName("a.b"), SnapshotBuilder.usageFileName("a_b"));
    }

    @Test
    void aComponentWithoutPagesHasNoUsageEntry() {
        ComponentEntry e = base("acme", "content/a", "A").usage(0, new ArrayList<PageRef>()).build();
        assertTrue(SnapshotBuilder.build(input(Arrays.asList(e))).usageFiles().isEmpty());
    }

    @Test
    void anEmptyRunStillProducesALibraryThatSaysEmpty() {
        SnapshotFiles f = SnapshotBuilder.build(input(new ArrayList<ComponentEntry>()));
        String m = text(f.library());
        assertTrue(m.contains("\"componentCount\":0"), m);
        assertTrue(m.contains("\"state\":\"empty\""), m);
        assertTrue(m.contains("\"components\":[]"), m);
        assertTrue(f.usageFiles().isEmpty());
    }

    @Test
    void nothingInternalCanReachPublish() {
        ComponentEntry c = base("acme", "content/a", "Hero from /apps/acme/components/a")
                .description("Edit /apps/acme/components/a/_cq_dialog or ask /home/users/x/alice")
                .superType("/libs/core/wcm/components/teaser/v2/teaser")
                .dialog(true, true, false, false, Collections.singletonList(new DialogField("./title", "Title at /conf/acme/x", "textfield", true)))
                .build();
        SnapshotInput in = new SnapshotInput(T, "0.1.0", "Lib /apps/x", "d", "published", "h",
                Collections.singletonList(new ProjectStatus("acme", ProjectStatus.State.FAILED, 0, "Cannot read /apps/acme/x as /home/users/s/svc", "/content/dam/acme/catalog")),
                Collections.singletonList(c));
        SnapshotFiles f = SnapshotBuilder.build(in);
        List<String> all = new ArrayList<String>();
        all.add(text(f.library()));
        for (byte[] b : f.usageFiles().values()) {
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
    void imagePathsHaveNoPlaceToLive() {
        for (java.lang.reflect.Field f : ComponentEntry.class.getFields()) {
            String n = f.getName().toLowerCase();
            assertFalse(n.contains("thumbnail") || n.contains("readme") || n.contains("image") || n.equals("path"), f.getName());
        }
    }

    /** Owner decision 2026-11-27: the detail page shows the default of a dialog field. It is what the dialog (code) ships with, and it is redacted like every text. */
    @Test
    void aDialogDefaultIsDefinitionDataAndIsRedacted() {
        ComponentEntry c = base("acme", "content/a", "A").dialog(true, false, false, false, Arrays.asList(new DialogField("./root", "Root", "x/textfield", false, "", "",
                "String", false, "see /home/users/jo/x", "", "", "", false, new ArrayList<DialogField.Option>()))).build();
        String json = text(SnapshotBuilder.build(input(Arrays.asList(c))).library());
        assertTrue(json.contains("\"defaultValue\":\"see [path]\""), json);
        assertFalse(json.contains("/home/"), json);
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
                    SnapshotBuilder.build(new SnapshotInput(T, "0.1.0", "L", "d", "published", "h",
                            Collections.singletonList(new ProjectStatus("acme", ProjectStatus.State.OK, 0, "", root)), new ArrayList<ComponentEntry>()));
                }
            }, String.valueOf(root));
        }
    }

    @Test
    void theTechnicalDetailIsWrittenReadBackAndRedacted() {
        ComponentTech tech = new ComponentTech(
                Arrays.asList(new ComponentTech.ChainNode("acme/components/content/a", "A", "see /apps/x/y", "project", "acme", "Content", false, false, false, false,
                        Arrays.asList("a.html"), Arrays.asList("acme.a"), ""),
                        new ComponentTech.ChainNode("core/wcm/components/teaser/v2/teaser", "Teaser", "", "core", "", ".core", false, true, true, true,
                                Arrays.<String>asList(), Arrays.<String>asList(), "")),
                Arrays.asList("*/parsys"), Arrays.<String>asList(), true, "section.a", "a", true, "core/wcm/components/teaser/v2/teaser",
                Arrays.asList(new ComponentTech.NameValue("cq:editConfig", "edit")), Arrays.asList(new ComponentTech.Part("a.html", "script", "HTL script")),
                Arrays.asList(new ComponentTech.NameValue("componentGroup", "Content in /home/users/jo")),
                Arrays.asList(new DialogField("./size", "Size", "x/select", false, "Styles", "Pick one", "String", true, "S", "validator x", "Pick", "Up to 3", false, Arrays.asList(new DialogField.Option("S", "s", true)))), "core/wcm/components/teaser/v2/teaser");
        ComponentEntry c = base("acme", "content/a", "A").tech(tech).build();
        String json = text(SnapshotBuilder.build(input(Arrays.asList(c))).library());
        com.dept.addons.core.inventory.site.SnapshotData.Document d = new com.google.gson.Gson().fromJson(json, com.dept.addons.core.inventory.site.SnapshotData.Document.class);
        com.dept.addons.core.inventory.site.SnapshotData.Tech t = d.components.get(0).tech;
        assertEquals(2, t.chain.size());
        assertEquals("core", t.chain.get(1).origin);
        assertTrue(t.chain.get(1).ownDesignDialog);
        assertEquals("see [path]", t.chain.get(0).description);
        assertEquals("Content in [path]", t.properties.get(0).value);
        assertEquals("Styles", t.designFields.get(0).tab);
        assertEquals("S", t.designFields.get(0).defaultValue);
        assertEquals("s", t.designFields.get(0).options.get(0).value);
        assertTrue(t.designFields.get(0).dataTypeDeclared);
        assertEquals("section.a", t.htmlTag);
        assertTrue(t.inplaceEditing && t.noDecoration);
        assertEquals("core/wcm/components/teaser/v2/teaser", t.dialogFrom);
    }
}
