package com.dept.addons.core.common.settings;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceUtil;
import org.apache.sling.api.resource.ValueMap;

/**
 * Reads and writes the settings of one add-on under {@code <root>/settings}: the properties of that node and one list of
 * child nodes. Writes use the caller's resolver, so the repository's own permissions decide who may change settings;
 * the property {@code version} is an optimistic lock. What the properties mean is the add-on's business.
 */
public final class VersionedSettings {

    private static final String VERSION = "version";

    /** The settings changed since the person loaded them. */
    public static final class Conflict extends Exception {
        private static final long serialVersionUID = 1L;

        private final long expected;
        private final long actual;

        Conflict(long expected, long actual) {
            super("The settings were changed by someone else (you had version " + expected + ", the saved one is " + actual + ")");
            this.expected = expected;
            this.actual = actual;
        }

        public long getExpectedVersion() {
            return expected;
        }

        public long getActualVersion() {
            return actual;
        }
    }

    /** What is stored, without the repository's own ({@code jcr:}, {@code sling:}) properties on the settings node. */
    public static final class Stored {
        public final Map<String, Object> properties;
        /** Node name to the properties of each node of the list, in the stored order. */
        public final Map<String, ValueMap> children;

        private Stored(Map<String, Object> properties, Map<String, ValueMap> children) {
            this.properties = properties;
            this.children = children;
        }

        /** 0 when the node carries no version. */
        public long version() {
            Object version = properties.get(VERSION);
            return version instanceof Number ? ((Number) version).longValue() : 0L;
        }
    }

    private final String root;
    private final String list;

    /**
     * @param root the add-on's own folder under {@code /conf}
     * @param list the name of the child node of the settings node that holds the list
     */
    public VersionedSettings(String root, String list) {
        this.root = root;
        this.list = list;
    }

    /** The path of the settings node. */
    public String path() {
        return root + "/settings";
    }

    /** What is saved, or null when nothing was saved or the caller cannot read it. */
    public Stored load(ResourceResolver resolver) {
        Resource node = resolver.getResource(path());
        if (node == null) {
            return null;
        }
        Map<String, Object> properties = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, Object> e : node.getValueMap().entrySet()) {
            if (isOwn(e.getKey())) {
                properties.put(e.getKey(), e.getValue());
            }
        }
        Map<String, ValueMap> children = new LinkedHashMap<String, ValueMap>();
        Resource folder = node.getChild(list);
        if (folder != null) {
            for (Resource child : folder.getChildren()) {
                children.put(child.getName(), child.getValueMap());
            }
        }
        return new Stored(properties, children);
    }

    /**
     * Replaces the settings as the caller, commits and returns the new version.
     *
     * @param properties the properties of the settings node; its {@code version} is set here
     * @param children   node name to properties, for each node of the list
     * @throws Conflict when the saved version is not {@code expectedVersion}
     */
    public long save(ResourceResolver resolver, Map<String, Object> properties, Map<String, Map<String, Object>> children,
            long expectedVersion) throws Conflict, PersistenceException {
        Stored saved = load(resolver);
        long current = saved == null ? 0L : saved.version();
        if (current != expectedVersion) {
            throw new Conflict(expectedVersion, current);
        }
        long next = current + 1;
        try {
            ResourceUtil.getOrCreateResource(resolver, root, "sling:Folder", "sling:Folder", false);
            Resource node = ResourceUtil.getOrCreateResource(resolver, path(), "nt:unstructured", "sling:Folder", false);
            ModifiableValueMap values = node.adaptTo(ModifiableValueMap.class);
            if (values == null) {
                throw new PersistenceException("The settings node cannot be modified by this user");
            }
            List<String> stale = new ArrayList<String>();
            for (String key : values.keySet()) {
                if (isOwn(key)) {
                    stale.add(key);
                }
            }
            for (String key : stale) {
                values.remove(key);
            }
            values.putAll(properties);
            values.put(VERSION, Long.valueOf(next));
            Resource old = node.getChild(list);
            if (old != null) {
                resolver.delete(old);
            }
            Resource folder = resolver.create(node, list, unstructured(new LinkedHashMap<String, Object>()));
            for (Map.Entry<String, Map<String, Object>> child : children.entrySet()) {
                resolver.create(folder, child.getKey(), unstructured(new LinkedHashMap<String, Object>(child.getValue())));
            }
            resolver.commit();
        } catch (PersistenceException e) {
            resolver.revert();
            throw e;
        }
        return next;
    }

    private static boolean isOwn(String property) {
        return !property.startsWith("jcr:") && !property.startsWith("sling:");
    }

    private static Map<String, Object> unstructured(Map<String, Object> properties) {
        properties.put("jcr:primaryType", "nt:unstructured");
        return properties;
    }
}
