package com.dept.addons.core.inventory.console;

import com.dept.addons.core.inventory.settings.InventorySettings;
import com.dept.addons.core.inventory.settings.SettingsTree;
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
 * Reads and writes the settings under {@code /conf/dept-addons/component-inventory/settings}. This class only copies the
 * map form ({@link SettingsTree}, tested on its own) to and from nodes. Writes use the caller's resolver, so the
 * repository's own permissions decide who may change settings; {@code version} is an optimistic lock.
 */
public final class SettingsStore {

    public static final String ROOT = "/conf/dept-addons/component-inventory";
    static final String SETTINGS = ROOT + "/settings";
    static final String PROJECTS = SETTINGS + "/projects";

    /** The settings changed since the person loaded them. */
    public static final class Conflict extends Exception {
        private static final long serialVersionUID = 1L;

        Conflict(long expected, long actual) {
            super("The settings were changed by someone else (you had version " + expected + ", the saved one is " + actual + ")");
        }
    }

    private SettingsStore() {
    }

    /** The saved settings, or the defaults of an unconfigured instance when nothing was saved. */
    public static InventorySettings load(ResourceResolver resolver) {
        Resource node = resolver.getResource(SETTINGS);
        if (node == null) {
            return InventorySettings.initial();
        }
        Map<String, Object> props = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, Object> e : node.getValueMap().entrySet()) {
            if (!e.getKey().startsWith("jcr:") && !e.getKey().startsWith("sling:")) {
                props.put(e.getKey(), e.getValue());
            }
        }
        Map<String, Map<String, Object>> projects = new LinkedHashMap<String, Map<String, Object>>();
        Resource list = node.getChild("projects");
        if (list != null) {
            for (Resource p : list.getChildren()) {
                Map<String, Object> pp = new LinkedHashMap<String, Object>();
                ValueMap vm = p.getValueMap();
                String name = vm.get("name", p.getName());
                for (String k : new String[] {"contentRoots", "damRoots", "confRoots"}) {
                    String[] v = vm.get(k, String[].class);
                    if (v != null) {
                        pp.put(k, v);
                    }
                }
                projects.put(name, pp);
            }
        }
        return new SettingsTree(props, projects).toSettings();
    }

    /**
     * Saves the settings as the caller and returns the new version.
     *
     * @throws Conflict when the saved version is not {@code expectedVersion}
     */
    public static long save(ResourceResolver resolver, InventorySettings settings, long expectedVersion)
            throws Conflict, PersistenceException {
        long current = load(resolver).version;
        if (current != expectedVersion) {
            throw new Conflict(expectedVersion, current);
        }
        long next = current + 1;
        SettingsTree tree = SettingsTree.of(withVersion(settings, next));
        try {
            ResourceUtil.getOrCreateResource(resolver, ROOT, "sling:Folder", "sling:Folder", false);
            Resource node = ResourceUtil.getOrCreateResource(resolver, SETTINGS, "nt:unstructured", "sling:Folder", false);
            ModifiableValueMap mvm = node.adaptTo(ModifiableValueMap.class);
            if (mvm == null) {
                throw new PersistenceException("The settings node cannot be modified by this user");
            }
            List<String> stale = new ArrayList<String>();
            for (String k : mvm.keySet()) {
                if (!k.startsWith("jcr:") && !k.startsWith("sling:")) {
                    stale.add(k);
                }
            }
            for (String k : stale) {
                mvm.remove(k);
            }
            mvm.putAll(tree.properties);
            Resource old = node.getChild("projects");
            if (old != null) {
                resolver.delete(old);
            }
            Resource list = resolver.create(node, "projects", singleType("nt:unstructured"));
            for (Map.Entry<String, Map<String, Object>> p : tree.projects.entrySet()) {
                Map<String, Object> props = new LinkedHashMap<String, Object>(p.getValue());
                props.put("jcr:primaryType", "nt:unstructured");
                props.put("name", p.getKey()); // the console form (a multifield) reads each project's name from here
                resolver.create(list, p.getKey(), props);
            }
            resolver.commit();
        } catch (PersistenceException e) {
            resolver.revert();
            throw e;
        }
        return next;
    }

    private static Map<String, Object> singleType(String type) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("jcr:primaryType", type);
        return m;
    }

    private static InventorySettings withVersion(InventorySettings s, long version) {
        return new InventorySettings(version, s.title, s.description, s.pageParentPath, s.pageName, s.projects, s.schedule,
                s.publishEnabled, s.excludedGroups, s.whereUsed, s.pageCap, s.maxRunMinutes);
    }
}
