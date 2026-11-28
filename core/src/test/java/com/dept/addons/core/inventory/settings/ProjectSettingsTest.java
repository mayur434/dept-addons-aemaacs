package com.dept.addons.core.inventory.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.dept.addons.core.common.repository.PlatformFolders;
import org.junit.jupiter.api.Test;

class ProjectSettingsTest {

    @Test
    void layoutFollowsTheConventionOfTheExtension() {
        ProjectSettings p = ProjectSettings.defaultsFor("acme");
        assertEquals("/apps/acme/components", p.componentRoot());
        assertEquals("/content/acme", p.contentRoots.get(0));
        assertEquals("/content/dam/acme", p.damRoots.get(0));
        assertEquals("/conf/acme", p.confRoots.get(0));
        assertEquals("/content/dam/acme/catalog", p.assetRoot());
    }

    @Test
    void platformFoldersAreNotProjects() {
        for (String n : new String[] {"cq", "wcm", "dam", "sling", "granite", "libs", "dept-addons", "CQ", "acs-commons"}) {
            assertTrue(PlatformFolders.isPlatform(n), n);
        }
        for (String n : new String[] {"acme", "forms", "reports", "core", "my-site"}) {
            assertFalse(PlatformFolders.isPlatform(n), n);
        }
    }
}
