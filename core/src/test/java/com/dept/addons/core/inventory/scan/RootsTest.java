package com.dept.addons.core.inventory.scan;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class RootsTest {

    @Test
    void nestedAndDuplicateRootsAreDropped() {
        assertEquals(Arrays.asList("/content/acme", "/content/beta"),
                Roots.minimise(Arrays.asList("/content/acme/en", "/content/beta", "/content/acme", "/content/acme", "/content/acme/en/us")));
    }

    @Test
    void aSiblingWithTheSamePrefixIsNotNested() {
        assertEquals(Arrays.asList("/content/acme", "/content/acme-shop"), Roots.minimise(Arrays.asList("/content/acme-shop", "/content/acme")));
    }

    @Test
    void emptyStaysEmpty() {
        assertEquals(0, Roots.minimise(Arrays.<String>asList()).size());
    }
}
