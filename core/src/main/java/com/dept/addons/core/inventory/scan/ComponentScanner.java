package com.dept.addons.core.inventory.scan;

import com.dept.addons.core.inventory.snapshot.ComponentEntry;
import com.dept.addons.core.inventory.snapshot.DialogField;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Finds the components under one project's component root and reads what the library shows about each. A faithful port of
 * the extension's live-repository Java ({@code ComponentLibraryServlet#collectComponents} and {@code #addComponent}):
 *
 * <ul>
 *   <li>a component is a {@code cq:Component} node; it needs a {@code componentGroup} that is not excluded, and its folder
 *       name and super type must not mark it as structural (container, parsys, page);</li>
 *   <li>its {@code name} is the folder path under the component root, its category the first folder of that path;</li>
 *   <li>the dialog is its own or the inherited one, the quality score counts dialog, README, thumbnail, owner, status and
 *       version;</li>
 *   <li>README and thumbnail are looked up by path in {@code <assetRoot>/<name>/} (the DAM), never under {@code /apps}.</li>
 * </ul>
 *
 * <p>Two deliberate differences from the extension, both about load. The walk descends only into folders and components,
 * not into dialogs, clientlibs or files, so it reads a few hundred nodes per project instead of every node below it. And
 * every node costs a {@link RunBudget} checkpoint, so the scan can be stopped and is throttled.
 */
public final class ComponentScanner {

    static final String COMPONENT = "cq:Component";

    private ComponentScanner() {
    }

    public static ScanResult scan(Repo repo, String project, String componentRoot, String assetRoot, ScanConfig cfg,
            RunBudget budget) {
        RepoNode root = repo.get(componentRoot);
        if (root == null) {
            return new ScanResult(false, new ArrayList<ComponentEntry>(), 0, 0);
        }
        List<ComponentEntry> found = new ArrayList<ComponentEntry>();
        int hidden = 0;
        int structural = 0;
        Deque<RepoNode> stack = new ArrayDeque<RepoNode>();
        pushChildren(root, stack);
        while (!stack.isEmpty()) {
            RepoNode node = stack.pop();
            budget.checkpoint();
            if (COMPONENT.equals(node.primaryType())) {
                String group = node.string("componentGroup");
                if (group == null || group.isEmpty() || cfg.excludedGroups.contains(group)) {
                    hidden++;
                } else if (isStructural(node.name(), node.string("sling:resourceSuperType"), cfg)) {
                    structural++;
                } else {
                    found.add(component(repo, project, componentRoot, assetRoot, cfg, node, group, budget));
                }
            }
            pushChildren(node, stack);
        }
        return new ScanResult(true, found, hidden, structural);
    }

    private static void pushChildren(RepoNode node, Deque<RepoNode> stack) {
        List<RepoNode> kids = new ArrayList<RepoNode>();
        for (RepoNode c : node.children()) {
            if (isFolderOrComponent(c.primaryType())) {
                kids.add(c);
            }
        }
        for (int i = kids.size() - 1; i >= 0; i--) {
            stack.push(kids.get(i));
        }
    }

    private static boolean isFolderOrComponent(String t) {
        return COMPONENT.equals(t) || "nt:folder".equals(t) || "sling:Folder".equals(t) || "sling:OrderedFolder".equals(t);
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

    private static ComponentEntry component(Repo repo, String project, String componentRoot, String assetRoot, ScanConfig cfg,
            RepoNode node, String group, RunBudget budget) {
        String relativeName = node.path().substring(componentRoot.length() + 1);
        String resourceType = node.path().replaceFirst("^/apps/", "");
        String owner = orEmpty(node.string(cfg.ownerProperty));
        String status = orEmpty(node.string(cfg.statusProperty));
        String version = orEmpty(node.string(cfg.versionProperty));

        DialogReader.Found dialog = DialogReader.find(repo, node);
        boolean hasDialog = dialog != null;
        List<DialogField> fields = hasDialog ? DialogReader.fields(dialog.dialog, budget) : new ArrayList<DialogField>();
        boolean editConfig = node.child("_cq_editConfig") != null || node.child("cq:editConfig") != null;
        boolean designDialog = node.child("_cq_design_dialog") != null || node.child("cq:design_dialog") != null;

        RepoNode assets = repo.get(assetRoot + "/" + relativeName);
        boolean readme = assets != null && assets.child("README.md") != null;
        boolean thumbnail = false;
        if (assets != null) {
            List<String> names = new ArrayList<String>();
            for (RepoNode c : assets.children()) {
                budget.checkpoint();
                names.add(c.name());
            }
            thumbnail = ImageSelection.of(names, cfg.thumbnailNames).thumbnail != null;
        }
        Quality q = Quality.of(hasDialog, readme, thumbnail, owner, status, version);

        int slash = relativeName.indexOf('/');
        String categoryKey = slash > 0 ? relativeName.substring(0, slash) : "";
        String category = cfg.categoryLabels.containsKey(categoryKey) ? cfg.categoryLabels.get(categoryKey) : prettify(categoryKey);
        String curated = orEmpty(node.string(cfg.subCategoryProperty));
        String subCategory = curated.isEmpty() ? group : curated;
        long created = node.millis("jcr:created");
        long updated = node.millis("jcr:lastModified");
        if (updated == 0) {
            updated = node.millis("cq:lastModified");
        }
        if (updated == 0) {
            updated = created;
        }
        String title = node.string("jcr:title");

        return ComponentEntry.builder(project, relativeName, resourceType)
                .title(title != null ? title : node.name())
                .description(orEmpty(node.string("jcr:description")))
                .group(group)
                .category(categoryKey, category)
                .subCategory(subCategory)
                .superType(orEmpty(node.string("sling:resourceSuperType")))
                .container(node.bool("cq:isContainer"))
                .dialog(hasDialog, hasDialog && !dialog.own, editConfig, designDialog, fields)
                .governance(owner, status, version, node.strings(cfg.tagsProperty))
                .dates(created, updated)
                .quality(readme, q.score, q.grade, q.missing)
                .build();
    }

    static String prettify(String key) {
        if (key == null || key.isEmpty()) {
            return "General";
        }
        return Character.toUpperCase(key.charAt(0)) + key.substring(1);
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }
}
