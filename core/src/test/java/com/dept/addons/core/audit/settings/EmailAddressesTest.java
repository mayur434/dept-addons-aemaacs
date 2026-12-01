package com.dept.addons.core.audit.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class EmailAddressesTest {

    @Test
    void onlyPlainAddressesAreValid() {
        for (String good : new String[] {"a@example.com", "first.last+tag@mail.example.co.in", "o'neil@example.com", "x@xn--p1ai.xn--p1ai"}) {
            assertTrue(EmailAddresses.isValid(good), good);
        }
        for (String bad : new String[] {null, "", "a", "a@", "@example.com", "a@@example.com", "a b@example.com", ".a@example.com",
            "a..b@example.com", "a@example", "a@-example.com", "a@example.com,b@example.com", "Name <a@example.com>",
            "a@example.com\nx", "a@example.123"}) {
            assertFalse(EmailAddresses.isValid(bad), String.valueOf(bad));
        }
    }

    @Test
    void theAllowListHoldsWholeDomainsAndEmptyAllowsNothing() {
        assertEquals(Arrays.asList("example.com", "dept.example.org"), new ArrayList<String>(
                EmailAddresses.domains(" Example.com ", "@dept.example.org", "*", "*.example.net", "", null)));
        assertTrue(EmailAddresses.isAllowed("a@EXAMPLE.com", EmailAddresses.domains("example.com")));
        assertFalse(EmailAddresses.isAllowed("a@sub.example.com", EmailAddresses.domains("example.com")));
        assertFalse(EmailAddresses.isAllowed("a@badexample.com", EmailAddresses.domains("example.com")));
        assertFalse(EmailAddresses.isAllowed("a@example.com", EmailAddresses.domains()));
        assertFalse(EmailAddresses.isAllowed("a@example.com", null));
    }

    @Test
    void addressesInATextAreMasked() {
        assertEquals("550 <j***@example.com>: refused; also m***@dept.example.org.",
                EmailAddresses.mask("550 <jane.doe@example.com>: refused; also max@dept.example.org."));
        assertEquals("Invalid address 'j***@example.com'", EmailAddresses.mask("Invalid address 'jane@example.com'"));
        assertEquals("to=j***@localhost", EmailAddresses.mask("to=jane@localhost"));
        assertEquals("", EmailAddresses.mask(null));
        assertEquals("nothing here", EmailAddresses.mask("nothing here"));
    }
}
