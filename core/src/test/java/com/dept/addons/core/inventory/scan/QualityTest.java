package com.dept.addons.core.inventory.scan;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class QualityTest {

    @Test
    void aCompleteComponentScoresOneHundred() {
        Quality q = Quality.of(true, true, true, "team", "active", "1.0");
        assertEquals(100, q.score);
        assertEquals("A", q.grade);
        assertEquals(0, q.missing.size());
    }

    @Test
    void theWeightsAreTheExtensions() {
        assertEquals(25, Quality.of(true, false, false, "", "", "").score);
        assertEquals(20, Quality.of(false, true, false, "", "", "").score);
        assertEquals(15, Quality.of(false, false, true, "", "", "").score);
        assertEquals(15, Quality.of(false, false, false, "o", "", "").score);
        assertEquals(15, Quality.of(false, false, false, "", "s", "").score);
        assertEquals(10, Quality.of(false, false, false, "", "", "v").score);
    }

    @Test
    void missingItemsAreNamedInTheExtensionsWords() {
        Quality q = Quality.of(false, false, false, "", "", "");
        assertEquals(0, q.score);
        assertEquals("F", q.grade);
        assertEquals(Arrays.asList("author dialog", "README documentation", "thumbnail", "owner", "lifecycle status", "version"), q.missing);
    }

    @Test
    void gradesChangeAtTheDocumentedBoundaries() {
        assertEquals("A", Quality.grade(90));
        assertEquals("B", Quality.grade(89));
        assertEquals("B", Quality.grade(80));
        assertEquals("C", Quality.grade(79));
        assertEquals("C", Quality.grade(70));
        assertEquals("D", Quality.grade(69));
        assertEquals("D", Quality.grade(60));
        assertEquals("F", Quality.grade(59));
    }
}
