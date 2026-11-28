package com.dept.addons.core.inventory.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class ProjectResolutionTest {

    private final AemContext context = new AemContext();

    private void component(String path) {
        context.create().resource(path, "jcr:primaryType", "cq:Component", "componentGroup", "G");
    }

    private ProjectResolution resolve(String project) {
        return ProjectResolution.of(context.resourceResolver(), project);
    }

    @Test
    void aProjectWithTheConventionalFoldersResolvesAllOfThem() {
        component("/apps/acme/components/content/hero");
        context.create().resource("/content/acme");
        context.create().resource("/content/dam/acme");
        context.create().resource("/conf/acme");
        ProjectResolution r = resolve("acme");
        assertTrue(r.valid);
        assertEquals("/apps/acme/components", r.componentRoot);
        assertTrue(r.componentRootExists && r.hasComponents);
        assertEquals("", r.message);
        assertEquals("/content/acme", r.content.path);
        assertEquals("/content/dam/acme", r.dam.path);
        assertEquals("/conf/acme", r.conf.path);
        assertTrue(r.content.exists && r.dam.exists && r.conf.exists);
        assertTrue(r.content.candidates.isEmpty(), "nothing to suggest when the conventional folder is there");
    }

    @Test
    void aMissingFolderIsReportedWithLookAlikes() {
        component("/apps/acme/components/content/hero");
        context.create().resource("/content/acme-eu");
        context.create().resource("/content/acme-us");
        context.create().resource("/content/unrelated");
        context.create().resource("/content/dam/acme-assets");
        ProjectResolution r = resolve("acme");
        assertFalse(r.content.exists);
        assertEquals(Arrays.asList("/content/acme-eu", "/content/acme-us"), r.content.candidates);
        assertEquals(Collections.singletonList("/content/dam/acme-assets"), r.dam.candidates);
        assertFalse(r.conf.exists);
        assertTrue(r.conf.candidates.isEmpty());
    }

    @Test
    void theAssetFolderNamedDamIsNeverSuggestedAsAPageFolder() {
        component("/apps/da/components/content/x");
        context.create().resource("/content/dam");
        ProjectResolution r = resolve("dam-site");
        assertTrue(r.content.candidates.isEmpty());
    }

    @Test
    void aProjectWithoutAComponentFolderOrComponentsSaysSo() {
        ProjectResolution none = resolve("ghost");
        assertTrue(none.valid);
        assertFalse(none.componentRootExists);
        assertEquals("/apps/ghost/components does not exist, or you may not read it", none.message);
        context.create().resource("/apps/empty/components/readme");
        ProjectResolution empty = resolve("empty");
        assertTrue(empty.componentRootExists);
        assertFalse(empty.hasComponents);
        assertEquals("/apps/empty/components has no components yet.", empty.message);
    }

    @Test
    void platformFoldersAndBadNamesAreNotProjects() {
        assertFalse(resolve("cq").valid);
        assertTrue(resolve("cq").message.contains("system folder"));
        assertFalse(resolve("../etc").valid);
        assertFalse(resolve("").valid);
        assertFalse(resolve(null).valid);
    }

    @Test
    void theAddOnsOwnFoldersAreNeverSuggested() {
        component("/apps/dept/components/content/x");
        context.create().resource("/content/dept-addons");
        context.create().resource("/content/dam/dept-addons");
        context.create().resource("/conf/dept-addons");
        ProjectResolution r = resolve("dept");
        assertTrue(r.content.candidates.isEmpty(), r.content.candidates.toString());
        assertTrue(r.dam.candidates.isEmpty(), r.dam.candidates.toString());
        assertTrue(r.conf.candidates.isEmpty(), r.conf.candidates.toString());
    }
}
