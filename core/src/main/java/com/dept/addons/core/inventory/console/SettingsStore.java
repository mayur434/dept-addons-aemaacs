package com.dept.addons.core.inventory.console;

import com.dept.addons.core.common.settings.VersionedSettings;
import com.dept.addons.core.inventory.settings.InventorySettings;
import com.dept.addons.core.inventory.settings.SettingsTree;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ValueMap;

/**
 * Reads and writes the settings under {@code /conf/dept-addons/component-inventory/settings}. This class only turns the
 * map form ({@link SettingsTree}, tested on its own) into what {@link VersionedSettings} stores. Writes use the caller's
 * resolver, so the repository's own permissions decide who may change settings; {@code version} is an optimistic lock.
 */
public final class SettingsStore {

    public static final String ROOT = "/conf/dept-addons/component-inventory";

    private static final VersionedSettings STORE = new VersionedSettings(ROOT, "projects");

    /** The settings changed since the person loaded them. */
    public static final class Conflict extends Exception {
        private static final long serialVersionUID = 1L;

        Conflict(VersionedSettings.Conflict cause) {
            super(cause.getMessage(), cause);
        }
    }

    private SettingsStore() {
    }

    /** The saved settings, or the defaults of an unconfigured instance when nothing was saved. */
    public static InventorySettings load(ResourceResolver resolver) {
        VersionedSettings.Stored stored = STORE.load(resolver);
        if (stored == null) {
            return InventorySettings.initial();
        }
        Map<String, Map<String, Object>> projects = new LinkedHashMap<String, Map<String, Object>>();
        for (Map.Entry<String, ValueMap> p : stored.children.entrySet()) {
            Map<String, Object> pp = new LinkedHashMap<String, Object>();
            String name = p.getValue().get("name", p.getKey());
            for (String k : new String[] {"contentRoots", "damRoots", "confRoots"}) {
                String[] v = p.getValue().get(k, String[].class);
                if (v != null) {
                    pp.put(k, v);
                }
            }
            projects.put(name, pp);
        }
        return new SettingsTree(stored.properties, projects).toSettings();
    }

    /**
     * Saves the settings as the caller and returns the new version.
     *
     * @throws Conflict when the saved version is not {@code expectedVersion}
     */
    public static long save(ResourceResolver resolver, InventorySettings settings, long expectedVersion)
            throws Conflict, PersistenceException {
        SettingsTree tree = SettingsTree.of(settings);
        Map<String, Map<String, Object>> projects = new LinkedHashMap<String, Map<String, Object>>();
        for (Map.Entry<String, Map<String, Object>> p : tree.projects.entrySet()) {
            Map<String, Object> props = new LinkedHashMap<String, Object>(p.getValue());
            props.put("name", p.getKey()); // the console form (a multifield) reads each project's name from here
            projects.put(p.getKey(), props);
        }
        try {
            return STORE.save(resolver, tree.properties, projects, expectedVersion);
        } catch (VersionedSettings.Conflict e) {
            throw new Conflict(e);
        }
    }
}
