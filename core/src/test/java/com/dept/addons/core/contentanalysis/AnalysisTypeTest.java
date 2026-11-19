package com.dept.addons.core.contentanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AnalysisTypeTest {

    @Test
    void idsAreUniqueAndRoundTrip() {
        Set<String> ids = new HashSet<String>();
        for (AnalysisType type : AnalysisType.values()) {
            assertTrue(ids.add(type.getId()), "duplicate id " + type.getId());
            assertEquals(type, AnalysisType.fromId(type.getId()));
            assertTrue(!type.getLabel().isEmpty() && !type.getDescription().isEmpty());
        }
    }

    @Test
    void theSupportedAnalysesAreExactlyTheRequestedOnes() {
        assertEquals(4, AnalysisType.values().length);
        assertEquals("overall", AnalysisType.OVERALL.getId());
        assertEquals("templates", AnalysisType.TEMPLATES.getId());
        assertEquals("components-pages", AnalysisType.COMPONENTS_WITH_PAGES.getId());
        assertEquals("components-templates", AnalysisType.COMPONENTS_WITH_TEMPLATES.getId());
    }

    @Test
    void rejectsUnknownIds() {
        assertThrows(IllegalArgumentException.class, () -> AnalysisType.fromId("nope"));
        assertThrows(IllegalArgumentException.class, () -> AnalysisType.fromId(null));
    }
}
