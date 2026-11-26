package com.dept.addons.core.inventory.scan;

import com.day.cq.wcm.api.components.Component;
import com.day.cq.wcm.api.components.ComponentManager;
import com.dept.addons.core.inventory.settings.ProjectSettings;
import com.dept.addons.core.inventory.snapshot.ComponentEntry;
import com.dept.addons.core.inventory.snapshot.DialogField;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ValueMap;

/**
 * Reads what the library shows about the components of one project, using the AEM component API. Only the project's own
 * folder {@code /apps/<project>/components} is read: the folder is walked, and each {@code cq:Component} node found is turned
 * into a {@code Component} with {@code ComponentManager#getComponent(path)}. The component list of the whole instance is never
 * loaded, so nothing outside the configured folder can appear. The rules are the extension's
 * ({@code ComponentLibraryServlet#addComponent}), with the console's choices on top:
 *
 * <ul>
 *   <li>a component in the {@code .hidden} group, or in a group the console excludes, is left out whether or not it is used on
 *       pages; one with <b>no</b> group is shown under {@value #OTHERS};</li>
 *   <li>helper components (container, grid, parsys, page) are left out unless the console switched that off, as are the names
 *       and super types the console lists ({@link ScanConfig#hides});</li>
 *   <li>its {@code name} is the folder path under the component root, its category the first folder of that path;</li>
 *   <li>the dialog is its own or the inherited one, the quality score counts dialog, README, thumbnail, owner, status and
 *       version;</li>
 *   <li>README and thumbnail are only looked up by path in {@code <assetRoot>/<name>/} (the DAM) to record that they exist; the
 *       library page reads them from the DAM when it is requested.</li>
 * </ul>
 */
public final class ComponentScanner {

    /** The group shown for a component that has none. */
    public static final String OTHERS = "Others";
    static final int MAX_DEPTH = 12;

    private ComponentScanner() {
    }

    public static ScanResult scan(ResourceResolver resolver, ComponentManager components, ProjectSettings project, ScanConfig cfg,
            RunBudget budget) {
        String root = project.componentRoot();
        Resource rootResource = resolver.getResource(root);
        if (rootResource == null) {
            return new ScanResult(false, new ArrayList<ComponentEntry>(), 0, 0);
        }
        List<Component> found = new ArrayList<Component>();
        collect(rootResource, components, budget, 0, found);
        List<ComponentEntry> entries = new ArrayList<ComponentEntry>();
        int hidden = 0;
        int structural = 0;
        for (Component c : found) {
            String group = c.getComponentGroup();
            String name = c.getPath().substring(root.length() + 1);
            if (group != null && !group.isEmpty() && cfg.excludedGroups.contains(group)) {
                hidden++;
            } else if (cfg.hides(name, c.getProperties().get("sling:resourceSuperType", String.class))) {
                structural++;
            } else {
                entries.add(entry(resolver, project, cfg, c, group == null || group.isEmpty() ? OTHERS : group, budget));
            }
        }
        return new ScanResult(true, entries, hidden, structural);
    }

    /** Walks the folders under the component root. A component is not entered: what is inside it (dialog, edit config) is not a component. */
    private static void collect(Resource folder, ComponentManager components, RunBudget budget, int depth, List<Component> out) {
        for (Resource child : folder.getChildren()) {
            budget.checkpoint();
            if ("cq:Component".equals(child.getValueMap().get("jcr:primaryType", String.class))) {
                Component c = components.getComponent(child.getPath());
                if (c != null) {
                    out.add(c);
                }
            } else if (depth < MAX_DEPTH) {
                collect(child, components, budget, depth + 1, out);
            }
        }
    }

    private static ComponentEntry entry(ResourceResolver resolver, ProjectSettings project, ScanConfig cfg, Component c, String group,
            RunBudget budget) {
        ValueMap props = c.getProperties();
        String name = c.getPath().substring(project.componentRoot().length() + 1);
        String owner = props.get(cfg.ownerProperty, "");
        String status = props.get(cfg.statusProperty, "");
        String version = props.get(cfg.versionProperty, "");

        DialogReader.Found dialog = DialogReader.find(resolver, c);
        boolean hasDialog = dialog != null;
        List<DialogField> fields = hasDialog ? DialogReader.fields(dialog.dialog, budget) : new ArrayList<DialogField>();

        Resource assets = resolver.getResource(project.assetRoot() + "/" + name);
        boolean readme = assets != null && assets.getChild("README.md") != null;
        boolean thumbnail = false;
        if (assets != null) {
            List<String> names = new ArrayList<String>();
            for (Resource child : assets.getChildren()) {
                budget.checkpoint();
                names.add(child.getName());
            }
            thumbnail = ImageSelection.of(names, cfg.thumbnailNames).thumbnail != null;
        }
        Quality q = Quality.of(hasDialog, readme, thumbnail, owner, status, version);

        int slash = name.indexOf('/');
        String categoryKey = slash > 0 ? name.substring(0, slash) : "";
        String category = cfg.categoryLabels.containsKey(categoryKey) ? cfg.categoryLabels.get(categoryKey) : prettify(categoryKey);
        String curated = props.get(cfg.subCategoryProperty, "");
        long created = millis(props, "jcr:created");
        long updated = millis(props, "jcr:lastModified");
        if (updated == 0) {
            updated = millis(props, "cq:lastModified");
        }
        if (updated == 0) {
            updated = created;
        }
        String title = c.getTitle();
        String description = c.getDescription();

        return ComponentEntry.builder(project.name, name, c.getResourceType())
                .title(title == null || title.isEmpty() ? c.getName() : title)
                .description(description == null ? "" : description)
                .group(group)
                .category(categoryKey, category)
                .subCategory(curated.isEmpty() ? group : curated)
                .superType(props.get("sling:resourceSuperType", ""))
                .container(c.isContainer())
                .dialog(hasDialog, hasDialog && !dialog.own, c.getLocalResource("cq:editConfig") != null,
                        c.getLocalResource("cq:design_dialog") != null, fields)
                .governance(owner, status, version, tags(props, cfg.tagsProperty))
                .dates(created, updated)
                .quality(readme, q.score, q.grade, q.missing)
                .tech(TechnicalReader.read(resolver, c, project.name, dialog, budget))
                .build();
    }

    private static long millis(ValueMap props, String key) {
        Calendar c = props.get(key, Calendar.class);
        return c == null ? 0L : c.getTimeInMillis();
    }

    private static List<String> tags(ValueMap props, String key) {
        List<String> out = new ArrayList<String>();
        String[] values = props.get(key, String[].class);
        if (values != null) {
            for (String v : values) {
                if (v != null && !v.isEmpty()) {
                    out.add(v);
                }
            }
        }
        return out;
    }

    /**
     * A folder name as a label in sentence case: {@code accidental-death-benefit} and {@code accidentalDeathBenefit} become
     * "Accidental death benefit". A word written in capitals ({@code FAQ}) is kept as it is.
     */
    static String prettify(String key) {
        if (key == null || key.trim().isEmpty()) {
            return "General";
        }
        String spaced = key.replaceAll("[-_.]+", " ").replaceAll("([a-z0-9])([A-Z])", "$1 $2").replaceAll("\\s+", " ").trim();
        if (spaced.isEmpty()) {
            return "General";
        }
        StringBuilder out = new StringBuilder();
        for (String word : spaced.split(" ")) {
            boolean acronym = word.length() > 1 && word.equals(word.toUpperCase(java.util.Locale.ROOT)) && !word.equals(word.toLowerCase(java.util.Locale.ROOT));
            String w = acronym ? word : word.toLowerCase(java.util.Locale.ROOT);
            out.append(out.length() == 0 ? Character.toUpperCase(w.charAt(0)) + w.substring(1) : " " + w);
        }
        return out.toString();
    }
}
