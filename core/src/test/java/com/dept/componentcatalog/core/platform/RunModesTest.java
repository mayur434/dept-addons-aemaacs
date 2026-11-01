package com.dept.componentcatalog.core.platform;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.apache.sling.settings.SlingSettingsService;
import org.junit.jupiter.api.Test;

class RunModesTest {

    /** A SlingSettingsService that only knows its run modes; every other method is unsupported. */
    private static SlingSettingsService withRunModes(String... modes) {
        final Set<String> set = new HashSet<String>(Arrays.asList(modes));
        return (SlingSettingsService) Proxy.newProxyInstance(
                RunModesTest.class.getClassLoader(),
                new Class<?>[] {SlingSettingsService.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getRunModes")) {
                        return set;
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test
    void authorIsRecognised() {
        assertTrue(RunModes.isAuthor(withRunModes("author", "dev", "crx3tar")));
    }

    @Test
    void publishAndMissingSettingsAreNotAuthor() {
        assertFalse(RunModes.isAuthor(withRunModes("publish", "prod")));
        assertFalse(RunModes.isAuthor(withRunModes()));
        assertFalse(RunModes.isAuthor(null));
    }
}
