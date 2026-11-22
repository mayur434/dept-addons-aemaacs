package com.dept.addons.core.inventory.scan;

import com.day.cq.wcm.api.components.Component;
import com.dept.addons.core.inventory.settings.ProjectSettings;
import com.dept.addons.core.inventory.snapshot.ComponentEntry;
import com.dept.addons.core.inventory.snapshot.DialogField;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ValueMap;

/**
 * Reads what the library shows about the components of one project, using the AEM component API. The components come from
 * {@code ComponentManager#getComponents()} (the same list the component browser uses), narrowed to the project's folder
 * {@code /apps/<project>/components}. The rules are the extension's ({@code ComponentLibraryServlet#addComponent}):
 *
 * <ul>
 *   <li>a component needs a {@code componentGroup} that is not excluded, and its folder name and super type must not mark it
 *       as structural (container, parsys, page);</li>
 *   <li>its {@code name} is the folder path under the component root, its category the first folder of that path;</li>
 *   <li>the dialog is its own or the inherited one, the quality score counts dialog, README, thumbnail, owner, status and
 *       version;</li>
 *   <li>README and thumbnail are looked up by path in {@code <assetRoot>/<name>/} (the DAM), never under {@code /apps}.</li>
 * </ul>
 */
public final class ComponentScanner {

    private ComponentScanner() {
    }

    /**
     * @param all every component of the instance, from {@code ComponentManager#getComponents()}; fetched once per run by the
     *            caller because it does not depend on the project
     */
    public static ScanResult scan(ResourceResolver resolver, Collection<Component> all, ProjectSettings project, ScanConfig cfg,
            RunBudget budget) {
        String root = project.componentRoot();
        if (resolver.getResource(root) == null) {
            return new ScanResult(false, new ArrayList<ComponentEntry>(), 0, 0);
        }
        List<ComponentEntry> found = new ArrayList<ComponentEntry>();
        int hidden = 0;
        int structural = 0;
        for (Component c : all) {
            if (!c.getPath().startsWith(root + "/")) {
                continue;
            }
            budget.checkpoint();
            String group = c.getComponentGroup();
            if (group == null || group.isEmpty() || cfg.excludedGroups.contains(group)) {
                hidden++;
            } else if (isStructural(c.getName(), c.getProperties().get("sling:resourceSuperType", String.class), cfg)) {
                structural++;
            } else {
                found.add(entry(resolver, project, cfg, c, group, budget));
            }
        }
        return new ScanResult(true, found, hidden, structural);
    }

    static boolean isStructural(String name, String superType, ScanConfig cfg) {
        if (name != null && cfg.excludedLeafNames.contains(name.toLowerCase(Locale.ROOT))) {
            return true;
        }
        if (superType != null && !superType.isEmpty()) {
            String needle = superType.toLowerCase(Locale.ROOT);
            for (String token : cfg.excludedSuperTypeTokens) {
                if (needle.contains(token)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static ComponentEntry entry(ResourceResolver resolver, ProjectSettings project, ScanConfig cfg, Component c, String group,
            RunBudget budget) {
        ValueMap props = c.getProperties();
        String name = c.getPath().substring(project.componentRoot().length() + 1);
        String owner = props.get(cfg.ownerProperty, "");
        String status = props.get(cfg.statusProperty, "");
        String version = props.get(cfg.versionProperty, "");

        DialogReader.Found dialog = DialogReader.find(c);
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

    static String prettify(String key) {
        if (key == null || key.isEmpty()) {
            return "General";
        }
        return Character.toUpperCase(key.charAt(0)) + key.substring(1);
    }
}
