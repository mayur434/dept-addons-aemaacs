package com.dept.addons.core.audit.component;

import static com.dept.addons.core.audit.component.ComponentFixtures.component;
import static com.dept.addons.core.audit.component.ComponentFixtures.dialog;
import static com.dept.addons.core.audit.component.ComponentFixtures.file;
import static com.dept.addons.core.audit.component.ComponentFixtures.node;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.common.run.RunBudget;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class ComponentReaderTest {

    private static final String A = "/apps/brand-a/components";
    private static final String TEXT = "core/wcm/components/text/v2/text";

    private final AemContext context = new AemContext();

    @BeforeEach
    void components() {
        component(context, A + "/content/plain-proxy", "sling:resourceSuperType", TEXT, "jcr:title", "Text",
                "componentGroup", "Brand A");
        component(context, A + "/content/rich", "sling:resourceSuperType", "/libs/" + TEXT);
        dialog(context, A + "/content/rich", "./title", "./title@TypeHint", "./link", "./link", "plain");
        file(context, A + "/content/rich/rich.html", "<div></div>");
        node(context, A + "/content/rich/clientlibs", "sling:Folder");
        node(context, A + "/content/rich/cq:editConfig", "cq:EditConfig");
        component(context, A + "/content/rich/item", "sling:resourceSuperType", "brand-a/components/content/rich");
        component(context, A + "/content/own");
        component(context, A + "/content/via-shared", "sling:resourceSuperType", "shared/components/base");
        component(context, A + "/overlay/not-a-proxy");
        // another project, not selected: only followed
        component(context, "/apps/shared/components/base", "sling:resourceSuperType", TEXT);
        dialog(context, "/apps/shared/components/base", "./shared");
        // never components of their own
        node(context, A + "/overlay/not-a-proxy/cq:dialog", "cq:Dialog");
        component(context, A + "/content/rich/clientlibs/stray");
        ComponentFixtures.commit(context);
    }

    private List<ComponentInfo> read(String... projects) throws IOException {
        return ComponentReader.read(context.resourceResolver(), Arrays.asList(projects), false, 100,
                RunBudget.standard(60000, 100000));
    }

    private static ComponentInfo named(List<ComponentInfo> components, String name) {
        for (ComponentInfo c : components) {
            if (c.name.equals(name)) {
                return c;
            }
        }
        throw new AssertionError("no component " + name);
    }

    @Test
    void onlyTheComponentsOfTheSelectedProjectsAreRead() throws IOException {
        List<String> names = new ArrayList<String>();
        for (ComponentInfo c : read("brand-a", "missing")) {
            names.add(c.name);
        }
        names.sort(null);
        assertEquals(Arrays.asList("content/own", "content/plain-proxy", "content/rich", "content/rich/item", "content/via-shared",
                "overlay/not-a-proxy"), names);
    }

    @Test
    void aProxyAddsNothingAndACustomizedOneSaysWhat() throws IOException {
        List<ComponentInfo> components = read("brand-a");
        ComponentInfo proxy = named(components, "content/plain-proxy");
        assertEquals("proxied", proxy.classification);
        assertEquals("Pure proxy of " + TEXT, proxy.classificationDetail);
        assertEquals("brand-a/components/content/plain-proxy", proxy.resourceType);
        assertEquals("Text", proxy.title);
        assertEquals("Brand A", proxy.group);
        assertEquals("brand-a", proxy.site);
        assertEquals("plain-proxy", proxy.baseName);
        assertTrue(proxy.dialogInherited, "a Core Component brings its dialog");
        assertTrue(proxy.fileHashes.isEmpty(), "no fingerprints unless asked for");

        ComponentInfo rich = named(components, "content/rich");
        assertEquals("proxied-customized", rich.classification);
        assertEquals(Arrays.asList("custom dialog", "custom HTL", "custom clientlib", "custom editConfig"), rich.customizations);
        assertEquals(TEXT, rich.ootbBase);
        assertEquals(2, rich.dialogFieldCount);
        assertEquals(2, rich.dialogTabCount);
        assertFalse(rich.dialogInherited);
    }

    @Test
    void theChainDecidesTheKindAndAnInheritedDialog() throws IOException {
        List<ComponentInfo> components = read("brand-a");
        ComponentInfo child = named(components, "content/rich/item");
        assertEquals("proxied", child.classification);
        assertEquals(Arrays.asList("brand-a/components/content/rich", TEXT), child.superTypeChain);
        assertTrue(child.dialogInherited);

        ComponentInfo own = named(components, "content/own");
        assertEquals("custom", own.classification);
        assertFalse(own.hasDialog);
        assertFalse(own.dialogInherited);

        ComponentInfo viaShared = named(components, "content/via-shared");
        assertEquals("proxied", viaShared.classification, "the chain goes through a project that was not selected");
        assertEquals(Arrays.asList("shared/components/base", TEXT), viaShared.superTypeChain);
        assertTrue(viaShared.dialogInherited);
    }

    @Test
    void aCircleOfSuperTypesEnds() throws IOException {
        component(context, "/apps/loop/components/one", "sling:resourceSuperType", "loop/components/two");
        component(context, "/apps/loop/components/two", "sling:resourceSuperType", "loop/components/one");
        ComponentFixtures.commit(context);
        assertEquals(Arrays.asList("loop/components/two"), named(read("loop"), "one").superTypeChain);
    }

    @Test
    void moreComponentsThanARunMayHoldEndsTheRead() {
        assertThrows(IllegalStateException.class, () -> ComponentReader.read(context.resourceResolver(), Arrays.asList("brand-a"),
                false, 2, RunBudget.standard(60000, 100000)));
    }

    @Test
    void theBudgetStopsTheRead() {
        RunBudget budget = RunBudget.standard(60000, 100000);
        budget.cancel();
        assertThrows(RunBudget.Aborted.class,
                () -> ComponentReader.read(context.resourceResolver(), Arrays.asList("brand-a"), false, 100, budget));
    }
}
