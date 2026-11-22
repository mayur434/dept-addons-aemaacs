package com.dept.addons.core.inventory.refresh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RetentionTest {

    private static Set<String> set(String... s) {
        return new HashSet<String>(Arrays.asList(s));
    }

    private static final String C1 = "catalog.aaaaaaaaaaaaaaaa.json";
    private static final String C2 = "catalog.bbbbbbbbbbbbbbbb.json";
    private static final String C3 = "catalog.cccccccccccccccc.json";

    @Test
    void currentAndPreviousGenerationAreKeptEverythingOlderGoes() {
        Set<String> existing = set(C1, C2, C3, "manifest.json", "manifest.previous.json");
        assertEquals(Arrays.asList(C1), Retention.toDelete(existing, set(C3), set(C2)));
    }

    @Test
    void aFileSharedByTwoGenerationsIsKept() {
        Set<String> existing = set(C1, C2, "detail-00.1111111111111111.json");
        assertEquals(Arrays.asList(C1), Retention.toDelete(existing, set(C2, "detail-00.1111111111111111.json"), set("detail-00.1111111111111111.json")));
    }

    @Test
    void onlyTheAddOnsOwnDataFilesAreEverDeleted() {
        Set<String> existing = set("manifest.json", "manifest.previous.json", "README.md", "logo.png", "catalog.json", "catalog.XYZ.json",
                "usage-acme.0123456789abcdef.json", "detail-07.0123456789abcdef.json", "usage-a b.0123456789abcdef.json");
        assertEquals(Arrays.asList("detail-07.0123456789abcdef.json", "usage-acme.0123456789abcdef.json"),
                Retention.toDelete(existing, set(), set()));
    }

    @Test
    void nothingToDeleteWhenNothingIsOld() {
        assertTrue(Retention.toDelete(set(C1, "manifest.json"), set(C1), set()).isEmpty());
    }
}
