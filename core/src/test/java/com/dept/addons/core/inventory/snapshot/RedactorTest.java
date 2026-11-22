package com.dept.addons.core.inventory.snapshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class RedactorTest {

    @Test
    void internalLocationsAreReplaced() {
        assertEquals("Cannot read [path] for [path].", Redactor.clean("Cannot read /apps/acme/components/x for /home/users/a/alice."));
        assertEquals("see [path] and ([path])", Redactor.clean("see /libs/core/wcm and (/var/dept-addons/jobs/1)"));
        assertEquals("[path]", Redactor.clean("/conf/acme/settings"));
    }

    @Test
    void contentPathsAndOrdinaryTextAreKept() {
        assertEquals("page /content/acme/en and /content/dam/acme/a.png", Redactor.clean("page /content/acme/en and /content/dam/acme/a.png"));
        assertEquals("/variant /etcetera /application", Redactor.clean("/variant /etcetera /application"));
        assertEquals("a / b", Redactor.clean("a / b"));
        assertNull(Redactor.clean(null));
    }
}
