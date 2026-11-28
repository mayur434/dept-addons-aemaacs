package com.dept.addons.core.audit;

import static com.dept.addons.core.audit.AuditStage.ANALYSE;
import static com.dept.addons.core.audit.AuditStage.COMPONENTS;
import static com.dept.addons.core.audit.AuditStage.FINALISE;
import static com.dept.addons.core.audit.AuditStage.FRAGMENTS;
import static com.dept.addons.core.audit.AuditStage.PREPARE;
import static com.dept.addons.core.audit.AuditStage.REPORT;
import static com.dept.addons.core.audit.AuditStage.TEMPLATES;
import static com.dept.addons.core.audit.AuditStage.USAGE;
import static java.util.Arrays.asList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AuditFocusTest {

    @Test
    void eachFocusQueuesOnlyTheStagesItNeeds() {
        assertEquals(asList(PREPARE, COMPONENTS, USAGE, ANALYSE, REPORT, FINALISE), AuditFocus.COMPONENT_USAGE.plan(false));
        assertEquals(asList(PREPARE, TEMPLATES, ANALYSE, REPORT, FINALISE), AuditFocus.TEMPLATE_USAGE.plan(false));
        assertEquals(asList(PREPARE, FRAGMENTS, ANALYSE, REPORT, FINALISE), AuditFocus.EXPERIENCE_FRAGMENTS.plan(false));
        assertEquals(asList(PREPARE, COMPONENTS, ANALYSE, REPORT, FINALISE), AuditFocus.CODE_HEALTH.plan(false));
        assertEquals(asList(PREPARE, COMPONENTS, USAGE, TEMPLATES, FRAGMENTS, ANALYSE, REPORT, FINALISE), AuditFocus.COMPLETE.plan(true));
        assertEquals(asList(PREPARE, COMPONENTS, USAGE, TEMPLATES, ANALYSE, REPORT, FINALISE), AuditFocus.COMPLETE.plan(false));
    }

    @Test
    void onlyCodeHealthReadsNoContent() {
        for (AuditFocus focus : AuditFocus.values()) {
            assertEquals(focus != AuditFocus.CODE_HEALTH, focus.readsContent(), focus.getId());
        }
        assertTrue(AuditFocus.CODE_HEALTH.fingerprintsComponents());
        assertFalse(AuditFocus.COMPONENT_USAGE.fingerprintsComponents());
    }

    @Test
    void idsAreStable() {
        assertEquals(AuditFocus.TEMPLATE_USAGE, AuditFocus.fromId("template-usage"));
        assertEquals("dept/addons/audit/components", AuditStage.COMPONENTS.getTopic());
        assertThrows(IllegalArgumentException.class, () -> AuditFocus.fromId("everything"));
        assertThrows(IllegalArgumentException.class, () -> PageStatusFilter.fromId("draft"));
    }
}
