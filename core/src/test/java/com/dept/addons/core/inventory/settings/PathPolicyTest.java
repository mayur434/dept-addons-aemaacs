package com.dept.addons.core.inventory.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.dept.addons.core.inventory.settings.PathPolicy.Kind;
import org.junit.jupiter.api.Test;

class PathPolicyTest {

    @Test
    void conventionalRootsAreAccepted() {
        assertNull(PathPolicy.check("/content/acme", Kind.CONTENT));
        assertNull(PathPolicy.check("/content/acme/us/en", Kind.CONTENT));
        assertNull(PathPolicy.check("/content/dam/acme", Kind.DAM));
        assertNull(PathPolicy.check("/conf/acme", Kind.CONF));
        assertNull(PathPolicy.check("/conf/global", Kind.CONF));
        assertNull(PathPolicy.check("/content/dept-addons", Kind.PAGE_PARENT));
        assertNull(PathPolicy.check("/content/acme/tools", Kind.PAGE_PARENT));
    }

    @Test
    void shapeProblemsAreRejected() {
        String[] bad = {null, "", "content/acme", "/content/acme/", "/content//acme", "/content/../conf/x", "/content/./acme",
            "/content/acme/..", "/content/ac me", "/content/acme?x=1", "/content/acme;a", "/content/acm\u00e9", "/content/a\nb"};
        for (String p : bad) {
            assertNotNull(PathPolicy.check(p, Kind.CONTENT), String.valueOf(p));
        }
    }

    @Test
    void rootsAreKeptInTheirOwnTree() {
        assertNotNull(PathPolicy.check("/conf/acme", Kind.CONTENT));
        assertNotNull(PathPolicy.check("/apps/acme", Kind.CONTENT));
        assertNotNull(PathPolicy.check("/content/dam/acme", Kind.CONTENT)); // assets go in the asset roots
        assertNotNull(PathPolicy.check("/content/acme", Kind.DAM));
        assertNotNull(PathPolicy.check("/content/dam/acme", Kind.CONF));
        assertNotNull(PathPolicy.check("/content/dam/acme", Kind.PAGE_PARENT));
        assertNotNull(PathPolicy.check("/contentacme", Kind.CONTENT));
        assertNotNull(PathPolicy.check("/content", Kind.CONTENT));
        assertNotNull(PathPolicy.check("/content/dam", Kind.DAM));
        assertNotNull(PathPolicy.check("/content/dam/acme/../../x", Kind.DAM));
    }

    @Test
    void tooBroadRootsAreRejected() {
        assertEquals("The path must be inside /content.", PathPolicy.check("/conf", Kind.CONTENT));
        assertNotNull(PathPolicy.check("/conf", Kind.CONF));
        assertNotNull(PathPolicy.check("/content/dam", Kind.DAM));
    }

    @Test
    void theAddOnsOwnFoldersCannotBeProjectRoots() {
        assertNotNull(PathPolicy.check("/content/dept-addons", Kind.CONTENT));
        assertNotNull(PathPolicy.check("/content/dept-addons/component-library", Kind.CONTENT));
        assertNotNull(PathPolicy.check("/content/dam/dept-addons", Kind.DAM));
        assertNotNull(PathPolicy.check("/conf/dept-addons/component-inventory", Kind.CONF));
    }

    @Test
    void aSiblingWithTheSamePrefixIsNotTheAddOnsFolder() {
        assertNull(PathPolicy.check("/content/dept-addons-demo", Kind.CONTENT));
        assertNull(PathPolicy.check("/content/dept-addonsx/x", Kind.PAGE_PARENT));
    }
}
