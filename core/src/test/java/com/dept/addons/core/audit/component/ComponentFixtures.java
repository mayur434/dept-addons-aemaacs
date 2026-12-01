package com.dept.addons.core.audit.component;

import io.wcm.testing.mock.aem.junit5.AemContext;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;

/** Builds components the way they are stored under /apps. */
final class ComponentFixtures {

    private ComponentFixtures() {
    }

    static Map<String, Object> props(String primaryType, Object... pairs) {
        Map<String, Object> values = new HashMap<String, Object>();
        values.put("jcr:primaryType", primaryType);
        for (int i = 0; i < pairs.length; i += 2) {
            values.put((String) pairs[i], pairs[i + 1]);
        }
        return values;
    }

    static Resource node(AemContext context, String path, String primaryType, Object... pairs) {
        return context.create().resource(path, props(primaryType, pairs));
    }

    static Resource component(AemContext context, String path, Object... pairs) {
        return node(context, path, "cq:Component", pairs);
    }

    static void file(AemContext context, String path, String text) {
        node(context, path, "nt:file");
        node(context, path + "/jcr:content", "nt:resource", "jcr:data",
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), "jcr:mimeType", "text/plain");
    }

    /** A dialog with one tab container of two tabs and the given fields in the first. */
    static void dialog(AemContext context, String component, String... fieldNames) {
        String tabs = component + "/cq:dialog/content/items/tabs";
        node(context, component + "/cq:dialog", "nt:unstructured", "jcr:title", "Properties");
        node(context, component + "/cq:dialog/content", "nt:unstructured");
        node(context, component + "/cq:dialog/content/items", "nt:unstructured");
        node(context, tabs, "nt:unstructured", "sling:resourceType", "granite/ui/components/coral/foundation/tabs");
        node(context, tabs + "/items", "nt:unstructured");
        node(context, tabs + "/items/one", "nt:unstructured", "jcr:title", "One");
        node(context, tabs + "/items/two", "nt:unstructured", "jcr:title", "Two");
        int i = 0;
        for (String name : fieldNames) {
            node(context, tabs + "/items/one/field" + i++, "nt:unstructured", "name", name,
                    "sling:resourceType", "granite/ui/components/coral/foundation/form/textfield");
        }
    }

    static void commit(AemContext context) {
        try {
            context.resourceResolver().commit();
        } catch (PersistenceException e) {
            throw new IllegalStateException(e);
        }
    }
}
