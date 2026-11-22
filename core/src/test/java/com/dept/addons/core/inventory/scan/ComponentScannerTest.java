package com.dept.addons.core.inventory.scan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.day.cq.wcm.api.components.Component;
import com.day.cq.wcm.api.components.ComponentManager;
import com.dept.addons.core.inventory.settings.ProjectSettings;
import com.dept.addons.core.inventory.snapshot.ComponentEntry;
import com.dept.addons.core.inventory.snapshot.DialogField;
import com.dept.addons.core.support.TestAem;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.GregorianCalendar;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;

@ExtendWith(AemContextExtension.class)
class ComponentScannerTest {

    private static final String ROOT = "/apps/acme/components";
    private static final ProjectSettings ACME = ProjectSettings.defaultsFor("acme");

    private final AemContext context = new AemContext();

    private void component(String path, String group, Object... more) {
        Object[] props = new Object[more.length + (group == null ? 2 : 4)];
        props[0] = "jcr:primaryType";
        props[1] = "cq:Component";
        int i = 2;
        if (group != null) {
            props[i++] = "componentGroup";
            props[i++] = group;
        }
        System.arraycopy(more, 0, props, i, more.length);
        context.create().resource(path, props);
    }

    private void field(String dialogPath, String node, String name, Object... more) {
        Object[] props = new Object[more.length + 4];
        props[0] = "name";
        props[1] = name;
        props[2] = "sling:resourceType";
        props[3] = "granite/ui/components/coral/foundation/form/textfield";
        System.arraycopy(more, 0, props, 4, more.length);
        context.create().resource(dialogPath + "/content/items/" + node, props);
    }

    private ScanResult scan() {
        return scan(ScanConfig.defaults(), TestAem.unlimited());
    }

    private ScanResult scan(ScanConfig cfg, RunBudget budget) {
        ComponentManager cm = context.resourceResolver().adaptTo(ComponentManager.class);
        Collection<Component> all = new java.util.ArrayList<Component>();
        collect(context.resourceResolver().getResource("/apps"), cm, all);
        collect(context.resourceResolver().getResource("/libs"), cm, all);
        return ComponentScanner.scan(context.resourceResolver(), all, ACME, cfg, budget);
    }

    private static void collect(org.apache.sling.api.resource.Resource r, ComponentManager cm, Collection<Component> out) {
        if (r == null) {
            return;
        }
        if ("cq:Component".equals(r.getValueMap().get("jcr:primaryType", String.class))) {
            out.add(cm.getComponent(r.getPath()));
        }
        for (org.apache.sling.api.resource.Resource c : r.getChildren()) {
            collect(c, cm, out);
        }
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
    void readsTheFieldsOfTheExtensionsCatalogEntry() {
        component(ROOT + "/content/hero", "Acme Content", "jcr:title", "Hero", "jcr:description", "Big banner", "cq:isContainer", true,
                "catalogOwner", "web", "catalogStatus", "active", "catalogVersion", "2.1.0", "catalogTags", new String[] {"hero", "banner"},
                "jcr:created", new GregorianCalendar(2026, 0, 1), "jcr:lastModified", new GregorianCalendar(2026, 5, 1));
        context.create().resource(ROOT + "/content/hero/cq:dialog", "jcr:primaryType", "nt:unstructured");
        field(ROOT + "/content/hero/cq:dialog", "title", "./title", "fieldLabel", "Headline");
        field(ROOT + "/content/hero/cq:dialog", "text", "./text");
        context.create().resource(ROOT + "/content/hero/cq:editConfig", "jcr:primaryType", "cq:EditConfig");

        ScanResult r = scan();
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
        assertEquals("Headline", c.dialog.get(0).label);
        assertEquals("web", c.owner);
        assertEquals("active", c.status);
        assertEquals("2.1.0", c.version);
        assertEquals(Arrays.asList("hero", "banner"), c.tags);
        assertEquals(new GregorianCalendar(2026, 0, 1).getTimeInMillis(), c.createdAt);
        assertEquals(new GregorianCalendar(2026, 5, 1).getTimeInMillis(), c.updatedAt);
    }

    @Test
    void theTitleFallsBackToTheFolderNameAndTheUpdateDateToTheCreationDate() {
        component(ROOT + "/content/plain", "G", "jcr:created", new GregorianCalendar(2026, 0, 1));
        ComponentEntry c = scan().components.get(0);
        assertEquals("plain", c.title);
        assertEquals(new GregorianCalendar(2026, 0, 1).getTimeInMillis(), c.updatedAt);
    }

    @Test
    void hiddenAndGrouplessComponentsAreLeftOutAndCounted() {
        component(ROOT + "/c/hidden", ".hidden");
        component(ROOT + "/c/nogroup", null);
        component(ROOT + "/c/emptygroup", "");
        component(ROOT + "/c/shown", "G");
        ScanResult r = scan();
        assertEquals(1, r.components.size());
        assertEquals(3, r.hidden);
    }

    @Test
    void hiddenIsLeftOutEvenWhenTheListOfExtraGroupsIsEmptyOrNamesOthers() {
        component(ROOT + "/c/h", ".hidden");
        component(ROOT + "/c/i", "Internal");
        component(ROOT + "/c/ok", "Public");
        ScanResult plain = scan(ScanConfig.defaults(Collections.<String>emptyList()), TestAem.unlimited());
        assertEquals(2, plain.components.size());
        ScanResult more = scan(ScanConfig.defaults(Arrays.asList("Internal")), TestAem.unlimited());
        assertEquals(1, more.components.size());
        assertNull(byName(more, "c/h"));
    }

    @Test
    void structuralComponentsAreLeftOutByNameAndBySuperType() {
        component(ROOT + "/structure/container", "G");
        component(ROOT + "/structure/Responsivegrid", "G");
        component(ROOT + "/structure/layout", "G", "sling:resourceSuperType", "core/wcm/components/container/v1/container");
        component(ROOT + "/structure/mypage", "G", "sling:resourceSuperType", "core/wcm/components/page/v3/page");
        component(ROOT + "/structure/teaser", "G", "sling:resourceSuperType", "core/wcm/components/teaser/v2/teaser");
        ScanResult r = scan();
        assertEquals(1, r.components.size());
        assertEquals("structure/teaser", r.components.get(0).name);
        assertEquals(4, r.structural);
    }

    @Test
    void aProxyInheritsTheDialogOfItsSuperComponentAndSaysSo() {
        component("/libs/core/wcm/components/teaser/v2/teaser", "Core");
        context.create().resource("/libs/core/wcm/components/teaser/v2/teaser/cq:dialog", "jcr:primaryType", "nt:unstructured");
        field("/libs/core/wcm/components/teaser/v2/teaser/cq:dialog", "t", "./jcr:title");
        field("/libs/core/wcm/components/teaser/v2/teaser/cq:dialog", "l", "./linkURL");
        component(ROOT + "/content/teaser", "G", "sling:resourceSuperType", "core/wcm/components/teaser/v2/teaser");
        ComponentEntry c = byName(scan(), "content/teaser");
        assertTrue(c.hasDialog);
        assertTrue(c.dialogInherited);
        assertEquals(2, c.dialog.size());
    }

    @Test
    void theSuperComponentChainIsFollowedAtMostSixLevels() {
        component(ROOT + "/content/leaf", "G", "sling:resourceSuperType", "chain/c1");
        for (int i = 1; i <= 8; i++) {
            component("/apps/chain/c" + i, "x", "sling:resourceSuperType", i < 8 ? "chain/c" + (i + 1) : "none/none");
        }
        context.create().resource("/apps/chain/c8/cq:dialog", "jcr:primaryType", "nt:unstructured");
        field("/apps/chain/c8/cq:dialog", "deep", "./deep");
        assertFalse(byName(scan(), "content/leaf").hasDialog, "a dialog more than six super components away is not found");
        context.create().resource("/apps/chain/c3/cq:dialog", "jcr:primaryType", "nt:unstructured");
        field("/apps/chain/c3/cq:dialog", "near", "./near");
        assertTrue(byName(scan(), "content/leaf").hasDialog);
    }

    @Test
    void dialogHelperAndHiddenSystemFieldsAreNotOptions() {
        component(ROOT + "/content/c", "G");
        context.create().resource(ROOT + "/content/c/cq:dialog", "jcr:primaryType", "nt:unstructured");
        String d = ROOT + "/content/c/cq:dialog";
        field(d, "a", "./title");
        context.create().resource(d + "/content/items/b", "name", "./title@Delete", "sling:resourceType", "x/hidden");
        context.create().resource(d + "/content/items/c", "name", "./title@TypeHint", "sling:resourceType", "x/hidden");
        context.create().resource(d + "/content/items/d", "name", "./sling:resourceType", "sling:resourceType", "x/hidden");
        context.create().resource(d + "/content/items/e", "name", "./jcr:primaryType", "sling:resourceType", "x/hidden");
        context.create().resource(d + "/content/items/f", "name", "./title", "sling:resourceType", "x/textfield");
        context.create().resource(d + "/content/items/g", "name", "notrelative", "sling:resourceType", "x/textfield");
        field(d, "h", "./text");
        context.create().resource(d + "/content/items/i", "name", "./must", "required", true, "jcr:title", "Must have");
        ComponentEntry e = scan().components.get(0);
        assertEquals(Arrays.asList("./title", "./text", "./must"), Arrays.asList(e.dialog.get(0).name, e.dialog.get(1).name, e.dialog.get(2).name));
        DialogField must = e.dialog.get(2);
        assertTrue(must.required);
        assertEquals("Must have", must.label, "jcr:title is the label when there is no fieldLabel");
        assertEquals("title", e.dialog.get(0).label, "the field name is the last-resort label");
    }

    @Test
    void readmeAndThumbnailAreLookedUpInTheDamNotUnderApps() {
        component(ROOT + "/content/hero", "G");
        context.create().resource(ROOT + "/content/hero/README.md", "jcr:primaryType", "nt:file");
        context.create().resource(ROOT + "/content/hero/thumbnail.png", "jcr:primaryType", "nt:file");
        ComponentEntry before = scan().components.get(0);
        assertFalse(before.documented, "a README under /apps does not count");
        assertTrue(before.qualityMissing.contains("README documentation"));
        assertTrue(before.qualityMissing.contains("thumbnail"));

        context.create().resource("/content/dam/acme/catalog/content/hero/README.md", "jcr:primaryType", "dam:Asset");
        context.create().resource("/content/dam/acme/catalog/content/hero/desktop.png", "jcr:primaryType", "dam:Asset");
        ComponentEntry after = scan().components.get(0);
        assertTrue(after.documented);
        assertFalse(after.qualityMissing.contains("README documentation"));
        assertFalse(after.qualityMissing.contains("thumbnail"), "the first image counts as the thumbnail");
    }

    @Test
    void categoryComesFromTheFirstFolderAndSubCategoryFromTheCuratedPropertyElseTheGroup() {
        component(ROOT + "/brand/content/hero", "Content", "catalogSubCategory", "Banners");
        component(ROOT + "/standalone", "Misc");
        ScanConfig cfg = ScanConfig.defaults().withCategoryLabels(Collections.singletonMap("brand", "Brand A"));
        ScanResult r = scan(cfg, TestAem.unlimited());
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
    void onlyTheProjectsOwnFolderIsRead() {
        component(ROOT + "/content/mine", "G");
        component("/apps/other/components/content/theirs", "G");
        component("/apps/acme-shop/components/content/similar", "G");
        ScanResult r = scan();
        assertEquals(1, r.components.size());
        assertNotNull(byName(r, "content/mine"));
    }

    @Test
    void aMissingRootIsReportedNotThrown() {
        ScanResult r = scan();
        assertFalse(r.rootFound);
        assertEquals(0, r.components.size());
    }

    @Test
    void aStoppedScanStops() {
        for (int i = 0; i < 20; i++) {
            component(ROOT + "/content/c" + i, "G");
        }
        final RunBudget b = TestAem.unlimited();
        b.cancel();
        assertThrows(RunBudget.Aborted.class, new Executable() {
            @Override
            public void execute() {
                scan(ScanConfig.defaults(), b);
            }
        });
    }
}
