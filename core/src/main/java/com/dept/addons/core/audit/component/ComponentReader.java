package com.dept.addons.core.audit.component;

import com.dept.addons.core.common.component.DialogReader;
import com.dept.addons.core.common.run.RunBudget;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * Reads the components of the selected projects, from {@code /apps/<project>/components} only. Super types are followed
 * node by node, never through a search, and never past the first component that ships with AEM.
 */
public final class ComponentReader {

    static final int MAX_CHAIN = 10;
    private static final String TABS = "granite/ui/components/coral/foundation/tabs";
    private static final String COMPONENT = "cq:Component";

    private final ResourceResolver resolver;
    private final RunBudget budget;
    private final int maximum;

    private final Map<String, ComponentInfo> found = new HashMap<String, ComponentInfo>();
    private final List<ComponentInfo> ordered = new ArrayList<ComponentInfo>();

    private ComponentReader(ResourceResolver resolver, RunBudget budget, int maximum) {
        this.resolver = resolver;
        this.budget = budget;
        this.maximum = maximum;
    }

    /**
     * @param fingerprints whether to fingerprint the files, for duplicate detection
     * @param maximum      the most components one run may hold
     * @throws IllegalStateException if the projects hold more components than that
     */
    public static List<ComponentInfo> read(ResourceResolver resolver, List<String> projects, boolean fingerprints, int maximum,
            RunBudget budget) throws IOException {
        ComponentReader reader = new ComponentReader(resolver, budget, maximum);
        for (String project : projects) {
            Resource components = resolver.getResource("/apps/" + project + "/components");
            if (components != null) {
                reader.walk(components, components.getPath(), project, fingerprints);
            }
        }
        for (ComponentInfo component : reader.ordered) {
            reader.derive(component);
        }
        return reader.ordered;
    }

    private void walk(Resource folder, String root, String project, boolean fingerprints) throws IOException {
        budget.checkpoint();
        if (COMPONENT.equals(folder.getValueMap().get("jcr:primaryType", String.class))) {
            add(folder, root, project, fingerprints);
        }
        for (Resource child : folder.getChildren()) {
            String name = child.getName();
            // dialogs and other cq: nodes, client libraries and files are parts of a component, not components
            if (!name.startsWith(".") && !name.startsWith("_cq_") && !name.contains(":") && !"clientlibs".equals(name)
                    && !"nt:file".equals(child.getValueMap().get("jcr:primaryType", String.class))) {
                walk(child, root, project, fingerprints);
            }
        }
    }

    private void add(Resource node, String root, String project, boolean fingerprints) throws IOException {
        if (ordered.size() >= maximum) {
            throw new IllegalStateException("The selected projects hold more than " + maximum + " components");
        }
        ComponentInfo c = new ComponentInfo();
        String relative = node.getPath().length() > root.length() ? node.getPath().substring(root.length() + 1) : "";
        c.name = relative.isEmpty() ? node.getName() : relative;
        c.title = node.getValueMap().get("jcr:title", node.getName());
        c.description = node.getValueMap().get("jcr:description", "");
        c.group = node.getValueMap().get("componentGroup", "");
        c.resourceType = ComponentTypes.normalise(node.getPath());
        c.superType = ComponentTypes.normalise(node.getValueMap().get("sling:resourceSuperType", ""));
        c.site = project;
        c.baseName = ComponentTypes.baseName(c.name);
        for (Resource child : node.getChildren()) {
            String name = child.getName();
            boolean file = "nt:file".equals(child.getValueMap().get("jcr:primaryType", String.class));
            c.hasHtl |= file && name.endsWith(".html") && !name.startsWith(".");
            c.hasJsp |= file && name.endsWith(".jsp") && !name.startsWith(".");
            c.hasReadme |= file && "README.md".equals(name);
            c.hasClientLib |= !file && "clientlibs".equals(name);
            c.hasEditConfig |= "cq:editConfig".equals(name);
            c.hasDesignDialog |= "cq:design_dialog".equals(name);
            c.hasClassicDialog |= !file && "dialog".equals(name);
            if ("cq:dialog".equals(name)) {
                c.hasDialog = true;
                c.dialogFieldCount = DialogReader.fields(child, budget).size();
                c.dialogTabCount = tabs(child);
            }
        }
        if (fingerprints) {
            c.fileHashes = Fingerprints.of(node, project, budget);
        }
        found.put(c.resourceType, c);
        ordered.add(c);
    }

    /** The items of every tab container in the dialog. */
    private int tabs(Resource node) {
        budget.checkpoint();
        int count = 0;
        if (TABS.equals(node.getValueMap().get("sling:resourceType", ""))) {
            Resource items = node.getChild("items");
            if (items != null) {
                for (Resource ignored : items.getChildren()) {
                    count++;
                }
            }
        }
        for (Resource child : node.getChildren()) {
            count += tabs(child);
        }
        return count;
    }

    /** Everything that depends on the other components: the chain, the kind, an inherited dialog. */
    private void derive(ComponentInfo c) {
        c.superTypeChain = chain(c.resourceType);
        String shipped = null;
        for (String ancestor : c.superTypeChain) {
            if (ComponentTypes.isShipped(ancestor)) {
                shipped = ancestor;
                break;
            }
        }
        if (ComponentTypes.isShipped(c.resourceType)) {
            classify(c, Classification.OOTB, "OOTB component", c.resourceType);
        } else if (shipped == null) {
            classify(c, Classification.CUSTOM, "No OOTB ancestor in super type chain", "");
        } else {
            if (c.hasDialog) {
                c.customizations.add("custom dialog");
            }
            if (c.hasHtl) {
                c.customizations.add("custom HTL");
            }
            if (c.hasClientLib) {
                c.customizations.add("custom clientlib");
            }
            if (c.hasEditConfig) {
                c.customizations.add("custom editConfig");
            }
            if (c.hasDesignDialog) {
                c.customizations.add("custom design dialog");
            }
            if (c.customizations.isEmpty()) {
                classify(c, Classification.PROXIED, "Pure proxy of " + shipped, shipped);
            } else {
                classify(c, Classification.PROXIED_CUSTOMIZED,
                        "Extends " + shipped + " with: " + String.join(", ", c.customizations), shipped);
            }
        }
        c.coreVersionHint = ComponentTypes.coreVersionHint(c.ootbBase);
        c.dialogInherited = !c.hasDialog && inheritsDialog(c);
    }

    private static void classify(ComponentInfo c, Classification kind, String detail, String base) {
        c.classification = kind.getId();
        c.classificationDetail = detail;
        c.ootbBase = base;
    }

    private List<String> chain(String resourceType) {
        List<String> chain = new ArrayList<String>();
        Set<String> seen = new HashSet<String>();
        seen.add(resourceType);
        String current = superTypeOf(resourceType);
        while (!current.isEmpty() && chain.size() < MAX_CHAIN && seen.add(current)) {
            chain.add(current);
            current = superTypeOf(current);
        }
        return chain;
    }

    /** A selected component's super type; for another project's component under /apps, its node's. */
    private String superTypeOf(String resourceType) {
        ComponentInfo known = found.get(resourceType);
        if (known != null) {
            return known.superType;
        }
        if (ComponentTypes.isShipped(resourceType)) {
            return "";
        }
        Resource node = resolver.getResource("/apps/" + resourceType);
        return node == null ? "" : ComponentTypes.normalise(node.getValueMap().get("sling:resourceSuperType", ""));
    }

    private boolean inheritsDialog(ComponentInfo c) {
        for (String ancestor : c.superTypeChain) {
            ComponentInfo parent = found.get(ancestor);
            if (parent != null) {
                if (parent.hasDialog) {
                    return true;
                }
            } else if (ancestor.startsWith("core/") || resolver.getResource("/apps/" + ancestor + "/cq:dialog") != null) {
                return true;
            }
        }
        return false;
    }
}
