package com.dept.addons.core.audit.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ComponentTypesTest {

    @Test
    void resourceTypesCompareEqualHoweverTheyAreWritten() {
        assertEquals("brand/components/hero", ComponentTypes.normalise(" /apps/brand/components/hero/ "));
        assertEquals("core/wcm/components/text/v2/text", ComponentTypes.normalise("/libs/core/wcm/components/text/v2/text"));
        assertEquals("", ComponentTypes.normalise(null));
    }

    @Test
    void whatShipsWithAemIsToldByItsResourceType() {
        assertTrue(ComponentTypes.isShipped("core/wcm/components/title/v3/title"));
        assertTrue(ComponentTypes.isShipped("/libs/wcm/foundation/components/responsivegrid"));
        assertFalse(ComponentTypes.isShipped("brand/components/title"));
        assertTrue(ComponentTypes.isLegacy("foundation/components/parsys"));
        assertTrue(ComponentTypes.isLegacy("wcm/foundation/components/text"));
        assertFalse(ComponentTypes.isLegacy("wcm/foundation/components/responsivegrid"));
    }

    @Test
    void anOlderCoreComponentGetsAdvice() {
        assertEquals("Core title v2 → v3 available (advisory; verify against your Core Components release)",
                ComponentTypes.coreVersionHint("core/wcm/components/title/v2/title"));
        assertEquals("", ComponentTypes.coreVersionHint("core/wcm/components/title/v3/title"));
        assertEquals("", ComponentTypes.coreVersionHint("core/wcm/components/unknown/v1/unknown"));
        assertEquals("", ComponentTypes.coreVersionHint(""));
    }

    @Test
    void versionFoldersDoNotChangeWhatAComponentIs() {
        assertEquals("teaser", ComponentTypes.baseName("content/teaser/v2"));
        assertEquals("teaser", ComponentTypes.baseName("content/teaser"));
        assertEquals("v2", ComponentTypes.baseName("v2"));
    }
}
