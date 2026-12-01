package com.dept.addons.core.common.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class VersionedSettingsTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);
    private final VersionedSettings store = new VersionedSettings("/conf/test-addon", "items");

    private ResourceResolver resolver() {
        return context.resourceResolver();
    }

    private static Map<String, Object> values(String key, Object value) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put(key, value);
        return out;
    }

    private static Map<String, Map<String, Object>> items(String... names) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<String, Map<String, Object>>();
        for (String name : names) {
            out.put(name, values("label", name.toUpperCase()));
        }
        return out;
    }

    @Test
    void thereIsNothingUntilSomethingIsSaved() {
        assertNull(store.load(resolver()));
    }

    @Test
    void propertiesAndTheListAreStoredInOrderAndTheVersionCounts() throws Exception {
        assertEquals(1, store.save(resolver(), values("title", "One"), items("b", "a"), 0));
        VersionedSettings.Stored saved = store.load(resolver());
        assertEquals(1, saved.version());
        assertEquals("One", saved.properties.get("title"));
        assertFalse(saved.properties.containsKey("jcr:primaryType"));
        assertEquals(Arrays.asList("b", "a"), new ArrayList<String>(saved.children.keySet()));
        assertEquals("A", saved.children.get("a").get("label", String.class));

        assertEquals(2, store.save(resolver(), values("other", "x"), Collections.<String, Map<String, Object>>emptyMap(), 1));
        saved = store.load(resolver());
        assertFalse(saved.properties.containsKey("title"));
        assertEquals(0, saved.children.size());
    }

    @Test
    void someoneElsesSaveIsNotOverwritten() throws Exception {
        store.save(resolver(), values("title", "One"), items(), 0);
        VersionedSettings.Conflict conflict = assertThrows(VersionedSettings.Conflict.class,
                () -> store.save(resolver(), values("title", "Two"), items(), 0));
        assertEquals(0, conflict.getExpectedVersion());
        assertEquals(1, conflict.getActualVersion());
        assertEquals("One", store.load(resolver()).properties.get("title"));
    }
}
