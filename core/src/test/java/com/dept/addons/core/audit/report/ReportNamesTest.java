package com.dept.addons.core.audit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;

class ReportNamesTest {

    private static final Instant DAY = Instant.parse("2026-11-30T23:59:00Z");

    @Test
    void theNameHoldsTheProjectsAndTheDay() {
        assertEquals("Component-Audit-brand-a_brand.b-2026-11-30",
                ReportNames.base(Arrays.asList("brand-a", "brand.b"), DAY));
    }

    @Test
    void unusualCharactersAreReplacedAndLongNamesCut() {
        assertEquals("Component-Audit-a-b-c-2026-11-30", ReportNames.base(Collections.singletonList("a/b:c"), DAY));
        String longName = String.join("", Collections.nCopies(30, "project"));
        String name = ReportNames.base(Arrays.asList(longName, "b", "c"), DAY);
        assertTrue(name.endsWith("-and-2-more-2026-11-30"), name);
        assertTrue(name.length() <= 120, name);
        assertTrue(ReportNames.base(Collections.singletonList(longName), DAY).length() <= 120);
    }
}
