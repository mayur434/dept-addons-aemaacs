package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.common.repository.ComponentFolder;
import com.dept.addons.core.common.validation.ValidationIssue;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class AuditPreflightTest {

    private final AemContext context = new AemContext();

    @BeforeEach
    void repository() {
        AuditFixtures.repository(context);
    }

    private List<ValidationIssue> check(AuditRequest request, AuditLimits limits) {
        return AuditPreflight.check(context.resourceResolver(), request, limits);
    }

    @Test
    void anExistingProjectAndFolderPass() {
        assertTrue(check(AuditFixtures.usage("u"), AuditLimits.DEFAULTS).isEmpty());
    }

    @Test
    void missingProjectsFoldersAndTemplatesAreNamed() {
        AuditRequest request = AuditRequest.builder(AuditFocus.TEMPLATE_USAGE, "u").project("brand-x")
                .contentRoot("/content/brand-x").template("/conf/brand-a/settings/wcm/templates/none").build(AuditLimits.DEFAULTS);
        List<ValidationIssue> issues = check(request, AuditLimits.DEFAULTS);
        assertEquals(3, issues.size());
        assertEquals("projects", issues.get(0).field);
        assertEquals("contentRoots", issues.get(1).field);
        assertEquals("templates", issues.get(2).field);
    }

    @Test
    void theComponentsOfAllSelectedProjectsCountTogether() {
        AuditRequest two = AuditRequest.builder(AuditFocus.CODE_HEALTH, "u").project("brand-a").project("brand-b")
                .build(AuditLimits.DEFAULTS);
        assertTrue(check(two, AuditLimits.of(4, 20, 10)).isEmpty());
        assertEquals("too-many-components", check(two, AuditLimits.of(3, 20, 10)).get(0).code);
        assertEquals("too-many-components", check(two, AuditLimits.of(1, 20, 10)).get(0).code);
    }

    @Test
    void countingStopsJustPastTheLimit() {
        assertEquals(2, ComponentFolder.count(context.resourceResolver().getResource("/apps/brand-a/components"), 10));
        assertEquals(2, ComponentFolder.count(context.resourceResolver().getResource("/apps/brand-a/components"), 1));
        assertEquals(1, ComponentFolder.count(context.resourceResolver().getResource("/apps/brand-a/components"), 0));
        assertEquals(0, ComponentFolder.count(null, 5));
    }
}
