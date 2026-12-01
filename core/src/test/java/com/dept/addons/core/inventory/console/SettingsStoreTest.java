package com.dept.addons.core.inventory.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.inventory.settings.InventorySettings;
import com.dept.addons.core.inventory.settings.ProjectSettings;
import com.dept.addons.core.inventory.settings.ScheduleSettings;
import com.dept.addons.core.inventory.settings.SettingsJson;
import com.dept.addons.core.inventory.settings.WhereUsedMode;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.Arrays;
import java.util.Collections;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** What Component Inventory stores and reads back, on a real repository (in memory). */
@ExtendWith(AemContextExtension.class)
class SettingsStoreTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);

    private ResourceResolver resolver() {
        return context.resourceResolver();
    }

    private static InventorySettings settings(String title, ProjectSettings... projects) {
        return new InventorySettings(0, title, "About", "/content/dept-addons", "component-library", Arrays.asList(projects),
                new ScheduleSettings(true, "0 0 2 * * ?"), true, Collections.singletonList("Internal"), WhereUsedMode.PUBLISHED, 250, 30);
    }

    private static ProjectSettings project(String name) {
        return new ProjectSettings(name, Collections.singletonList("/content/" + name), Collections.<String>emptyList(),
                Collections.singletonList("/conf/" + name));
    }

    @Test
    void nothingSavedGivesTheDefaults() {
        assertEquals(SettingsJson.toJson(InventorySettings.initial()), SettingsJson.toJson(SettingsStore.load(resolver())));
    }

    @Test
    void whatIsSavedComesBackWithTheNextVersion() throws Exception {
        InventorySettings first = settings("Acme", project("zeta"), project("acme"));
        assertEquals(1, SettingsStore.save(resolver(), first, 0));
        InventorySettings loaded = SettingsStore.load(resolver());
        assertEquals(SettingsJson.toJson(first.withVersion(1)), SettingsJson.toJson(loaded));
        assertEquals(Arrays.asList("zeta", "acme"), loaded.projectNames());

        Resource node = resolver().getResource("/conf/dept-addons/component-inventory/settings");
        assertEquals("nt:unstructured", node.getValueMap().get("jcr:primaryType", String.class));
        assertEquals("sling:Folder", node.getParent().getValueMap().get("jcr:primaryType", String.class));
        assertEquals("zeta", node.getChild("projects/zeta").getValueMap().get("name", String.class));
    }

    @Test
    void savingAgainReplacesTheProjectsAndRemovesOldProperties() throws Exception {
        SettingsStore.save(resolver(), settings("One", project("a"), project("b")), 0);
        Resource node = resolver().getResource("/conf/dept-addons/component-inventory/settings");
        node.adaptTo(org.apache.sling.api.resource.ModifiableValueMap.class).put("retiredOption", "x");
        resolver().commit();
        assertEquals(2, SettingsStore.save(resolver(), settings("Two", project("c")), 1));
        InventorySettings loaded = SettingsStore.load(resolver());
        assertEquals("Two", loaded.title);
        assertEquals(Collections.singletonList("c"), loaded.projectNames());
        assertFalse(resolver().getResource("/conf/dept-addons/component-inventory/settings").getValueMap().containsKey("retiredOption"));
    }

    @Test
    void anOutdatedVersionIsRefusedAndChangesNothing() throws Exception {
        SettingsStore.save(resolver(), settings("One"), 0);
        SettingsStore.Conflict conflict = assertThrows(SettingsStore.Conflict.class,
                () -> SettingsStore.save(resolver(), settings("Two"), 0));
        assertEquals("The settings were changed by someone else (you had version 0, the saved one is 1)", conflict.getMessage());
        assertEquals("One", SettingsStore.load(resolver()).title);
        assertTrue(!resolver().hasChanges());
    }
}
