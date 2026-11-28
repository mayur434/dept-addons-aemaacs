package com.dept.addons.core.inventory.scan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.day.cq.wcm.api.components.Component;
import com.day.cq.wcm.api.components.ComponentManager;
import com.dept.addons.core.common.component.DialogField;
import com.dept.addons.core.common.component.DialogReader;
import com.dept.addons.core.inventory.snapshot.ComponentTech;
import com.dept.addons.core.support.TestAem;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.Arrays;
import java.util.GregorianCalendar;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class TechnicalReaderTest {

    private final AemContext context = new AemContext();

    @BeforeEach
    void components() {
        // a Core Component two levels deep, with a dialog in tabs and a design dialog
        context.create().resource("/libs/core/wcm/components/title/v2/title", "jcr:primaryType", "cq:Component", "jcr:title", "Title (v2)",
                "componentGroup", ".core-content", "allowedParents", new String[] {"*/parsys", "/libs/core/wcm/components/container/v1/container"});
        context.create().resource("/libs/core/wcm/components/title/v2/title/title.html", "jcr:primaryType", "nt:file");
        context.create().resource("/libs/core/wcm/components/title/v2/title/cq:dialog", "jcr:primaryType", "nt:unstructured");
        context.create().resource("/libs/core/wcm/components/title/v2/title/cq:dialog/content/items/tabs",
                "sling:resourceType", "granite/ui/components/coral/foundation/tabs");
        context.create().resource("/libs/core/wcm/components/title/v2/title/cq:dialog/content/items/tabs/items/properties", "jcr:title", "Properties");
        context.create().resource("/libs/core/wcm/components/title/v2/title/cq:dialog/content/items/tabs/items/properties/items/title",
                "name", "./jcr:title", "sling:resourceType", "granite/ui/components/coral/foundation/form/textfield", "fieldLabel", "Title",
                "fieldDescription", "The text of the heading", "required", true, "maxlength", 120L);
        context.create().resource("/libs/core/wcm/components/title/v2/title/cq:dialog/content/items/tabs/items/properties/items/type",
                "name", "./type", "sling:resourceType", "granite/ui/components/coral/foundation/form/select", "fieldLabel", "Type");
        context.create().resource("/libs/core/wcm/components/title/v2/title/cq:dialog/content/items/tabs/items/properties/items/type/items/h1", "text", "H1", "value", "h1");
        context.create().resource("/libs/core/wcm/components/title/v2/title/cq:dialog/content/items/tabs/items/properties/items/type/items/h2", "text", "H2", "value", "h2", "selected", true);
        String items = "/libs/core/wcm/components/title/v2/title/cq:dialog/content/items/tabs/items/properties/items/";
        context.create().resource(items + "count", "name", "./count", "sling:resourceType", "granite/ui/components/coral/foundation/form/numberfield",
                "fieldLabel", "How many", "min", 1L, "max", 10L, "value", 3L, "emptyText", "1 to 10");
        context.create().resource(items + "countHint", "name", "./count@TypeHint", "sling:resourceType", "granite/ui/components/coral/foundation/form/hidden", "value", "Long");
        context.create().resource(items + "enabled", "name", "./enabled", "sling:resourceType", "granite/ui/components/coral/foundation/form/checkbox", "checked", true);
        context.create().resource(items + "slug", "name", "./slug", "sling:resourceType", "granite/ui/components/coral/foundation/form/textfield",
                "validation", "foundation.jcr.name");
        context.create().resource(items + "slug/granite:data", "regex", "^[a-z-]+$");
        context.create().resource("/libs/core/wcm/components/title/v2/title/cq:design_dialog", "jcr:primaryType", "nt:unstructured");
        context.create().resource("/libs/core/wcm/components/title/v2/title/cq:design_dialog/content/items/sizes",
                "name", "./sizes", "sling:resourceType", "granite/ui/components/coral/foundation/form/multifield", "fieldLabel", "Allowed sizes", "multiple", true);
        context.create().resource("/libs/core/wcm/components/title/v2/title/cq:editConfig", "jcr:primaryType", "cq:EditConfig",
                "cq:actions", new String[] {"edit", "delete"});
        context.create().resource("/libs/core/wcm/components/title/v2/title/cq:editConfig/cq:inplaceEditing", "cq:active", true, "cq:editorType", "title");
        context.create().resource("/libs/core/wcm/components/title/v2/title/cq:editConfig/cq:listeners", "afteredit", "REFRESH_PAGE");
        context.create().resource("/libs/core/wcm/components/title/v2/title/cq:htmlTag", "cq:tagName", "section", "class", "cmp title");

        context.create().resource("/libs/core/wcm/components/title/v3/title", "jcr:primaryType", "cq:Component", "jcr:title", "Title (v3)",
                "sling:resourceSuperType", "core/wcm/components/title/v2/title", "componentGroup", ".core-content");
        context.create().resource("/libs/core/wcm/components/title/v3/title/clientlibs", "jcr:primaryType", "cq:ClientLibraryFolder",
                "categories", new String[] {"core.wcm.components.title.v3"});

        context.create().resource("/apps/acme/components/title", "jcr:primaryType", "cq:Component", "jcr:title", "Acme title",
                "sling:resourceSuperType", "core/wcm/components/title/v3/title", "componentGroup", "Acme", "catalogOwner", "web",
                "cq:noDecoration", true, "jcr:created", new GregorianCalendar(2026, 0, 1), "jcr:createdBy", "someone", "cq:lastModifiedBy", "someone-else");
        context.create().resource("/apps/acme/components/title/title.html", "jcr:primaryType", "nt:file");
        context.create().resource("/apps/acme/components/title/title.js", "jcr:primaryType", "nt:file");
        context.create().resource("/apps/acme/components/title/clientlibs/site", "jcr:primaryType", "cq:ClientLibraryFolder", "categories", new String[] {"acme.title"});

        context.create().resource("/apps/acme/components/orphan", "jcr:primaryType", "cq:Component", "jcr:title", "Orphan",
                "sling:resourceSuperType", "acme/components/does-not-exist");
    }

    private ComponentTech read(String path) {
        ComponentManager cm = context.resourceResolver().adaptTo(ComponentManager.class);
        Component c = cm.getComponent(path);
        assertNotNull(c, path);
        return TechnicalReader.read(context.resourceResolver(), c, "acme", DialogReader.find(context.resourceResolver(), c), TestAem.unlimited());
    }

    @Test
    void theChainRunsFromTheComponentUpThroughCoreComponentsWithTheirOrigin() {
        ComponentTech t = read("/apps/acme/components/title");
        assertEquals(3, t.chain.size());
        assertEquals(Arrays.asList("acme/components/title", "core/wcm/components/title/v3/title", "core/wcm/components/title/v2/title"),
                Arrays.asList(t.chain.get(0).resourceType, t.chain.get(1).resourceType, t.chain.get(2).resourceType));
        assertEquals(Arrays.asList("project", "core", "core"), Arrays.asList(t.chain.get(0).origin, t.chain.get(1).origin, t.chain.get(2).origin));
        assertEquals("acme", t.chain.get(0).originName);
        assertEquals("Title (v3)", t.chain.get(1).title);
        assertEquals(Arrays.asList("title.html", "title.js"), t.chain.get(0).scripts);
        assertEquals(Arrays.asList("acme.title"), t.chain.get(0).clientLibraries);
        assertEquals(Arrays.asList("core.wcm.components.title.v3"), t.chain.get(1).clientLibraries);
        assertTrue(t.chain.get(2).ownDialog && t.chain.get(2).ownDesignDialog && t.chain.get(2).ownEditConfig);
        assertFalse(t.chain.get(0).ownDialog);
        assertEquals("", t.chain.get(0).unresolvedSuperType);
    }

    @Test
    void aSuperTypeThatCannotBeResolvedIsReportedNotHidden() {
        ComponentTech t = read("/apps/acme/components/orphan");
        assertEquals(1, t.chain.size());
        assertEquals("acme/components/does-not-exist", t.chain.get(0).unresolvedSuperType);
    }

    @Test
    void theDialogComesFromTheComponentThatHoldsItWithTabsHelpAndChoices() {
        ComponentTech t = read("/apps/acme/components/title");
        assertEquals("core/wcm/components/title/v2/title", t.dialogFrom);
        assertEquals("core/wcm/components/title/v2/title", t.designDialogFrom);
        ComponentManager cm = context.resourceResolver().adaptTo(ComponentManager.class);
        Component c = cm.getComponent("/apps/acme/components/title");
        DialogReader.Found found = DialogReader.find(context.resourceResolver(), c);
        assertFalse(found.own);
        java.util.List<DialogField> fields = DialogReader.fields(found.dialog, TestAem.unlimited());
        assertEquals(5, fields.size());
        DialogField title = fields.get(0);
        assertEquals("Properties", title.tab);
        assertEquals("The text of the heading", title.description);
        assertEquals("Up to 120 characters", title.limits);
        assertEquals("String", title.dataType);
        assertFalse(title.dataTypeDeclared);
        assertTrue(title.required);
        DialogField type = fields.get(1);
        assertEquals(2, type.options.size());
        assertEquals("H2", type.options.get(1).text);
        assertEquals("h2", type.options.get(1).value);
        assertTrue(type.options.get(1).selected);
        assertEquals("H2 (h2)", type.defaultValue);
        DialogField count = fields.get(2);
        assertEquals("Long", count.dataType);
        assertTrue(count.dataTypeDeclared, "the @TypeHint field declares the data type");
        assertEquals("3", count.defaultValue);
        assertEquals("Minimum 1, maximum 10", count.limits);
        assertEquals("1 to 10", count.placeholder);
        DialogField enabled = fields.get(3);
        assertEquals("Boolean", enabled.dataType);
        assertEquals("Checked", enabled.defaultValue);
        DialogField slug = fields.get(4);
        assertEquals("validator foundation.jcr.name; regex ^[a-z-]+$", slug.validation);
        assertEquals(1, t.designFields.size());
        assertTrue(t.designFields.get(0).multiple);
        assertEquals("String[]", t.designFields.get(0).dataType);
    }

    @Test
    void editorBehaviourAndPlacementAreFoundAlongTheChain() {
        ComponentTech t = read("/apps/acme/components/title");
        assertEquals(Arrays.asList("*/parsys", "core/wcm/components/container/v1/container"), t.allowedParents);
        assertTrue(t.inplaceEditing);
        assertEquals("section.cmp.title", t.htmlTag);
        assertTrue(t.noDecoration);
        assertEquals("Defined by", t.editConfig.get(0).name);
        assertEquals("core/wcm/components/title/v2/title", t.editConfig.get(0).value);
        boolean listener = false;
        for (ComponentTech.NameValue nv : t.editConfig) {
            listener |= nv.name.equals("Listener afteredit") && nv.value.equals("REFRESH_PAGE");
        }
        assertTrue(listener, t.editConfig.toString());
    }

    @Test
    void partsAndPropertiesListWhatIsThereWithoutUsersOrDates() {
        ComponentTech t = read("/apps/acme/components/title");
        java.util.List<String> parts = new java.util.ArrayList<String>();
        for (ComponentTech.Part p : t.parts) {
            parts.add(p.name + ":" + p.kind);
        }
        java.util.Collections.sort(parts);
        assertEquals(Arrays.asList("clientlibs:clientlib", "title.html:script", "title.js:script"), parts);
        java.util.List<String> names = new java.util.ArrayList<String>();
        for (ComponentTech.NameValue p : t.properties) {
            names.add(p.name);
        }
        assertTrue(names.contains("componentGroup") && names.contains("sling:resourceSuperType") && names.contains("cq:noDecoration"), names.toString());
        assertFalse(names.contains("jcr:createdBy") || names.contains("cq:lastModifiedBy") || names.contains("jcr:created") || names.contains("jcr:primaryType"), names.toString());
    }

    @Test
    void valuesAreShortRedactedTextAndPathsAreResourceTypes() {
        assertEquals("acme/components/x", TechnicalReader.format("/apps/acme/components/x"));
        assertEquals("see [path]", TechnicalReader.format("see /home/users/a/b"));
        assertEquals("a, b", TechnicalReader.format(new String[] {"a", "b"}));
        assertEquals(TechnicalReader.MAX_VALUE, TechnicalReader.format(new String(new char[500]).replace('\0', 'x')).length());
        assertEquals(null, TechnicalReader.format(new Object()));
    }

    @Test
    void originTellsProjectFromOtherAppsCoreAndPlatform() {
        assertEquals("project", TechnicalReader.origin("/apps/acme/components/a", "acme")[0]);
        assertEquals("app", TechnicalReader.origin("/apps/base/components/a", "acme")[0]);
        assertEquals("base", TechnicalReader.origin("/apps/base/components/a", "acme")[1]);
        assertEquals("core", TechnicalReader.origin("/libs/core/wcm/components/a", "acme")[0]);
        assertEquals("platform", TechnicalReader.origin("/libs/wcm/foundation/components/a", "acme")[0]);
    }
}
