package com.dept.addons.core.inventory.scan;

import com.day.cq.wcm.api.components.Component;
import com.dept.addons.core.inventory.snapshot.DialogField;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ValueMap;

/**
 * Finds a component's author dialog (or its design dialog) and lists the fields an author can configure. The component and its
 * super components come from the AEM {@link Component} API, which follows {@code sling:resourceSuperType} through the search
 * path; what the API does not give is the content of a Granite dialog, so the fields are read from the dialog's resources: the
 * nodes named {@code ./something}, without the helper fields ({@code ./title@Delete}) and the hidden {@code ./sling:*} and
 * {@code ./jcr:*} fields. Besides the name, label, type and "required", each field carries the title of its tab, its help text
 * and a short summary of its choices or limits. Default values are never read.
 */
public final class DialogReader {

    static final int MAX_SUPER_TYPE_DEPTH = 6;
    static final String DIALOG = "cq:dialog";
    static final String DESIGN_DIALOG = "cq:design_dialog";
    static final int MAX_OPTIONS = 8;
    static final int MAX_DETAIL = 160;
    private static final Pattern HELPER = Pattern.compile(".*@(Delete|TypeHint|DefaultValue|ValueFrom|MoveFrom|CopyFrom|IgnoreBlanks)$");

    private DialogReader() {
    }

    /** The dialog resource, whether it is the component's own, and the resource type of the component that holds it. */
    public static final class Found {
        public final Resource dialog;
        public final boolean own;
        public final String fromType;

        Found(Resource dialog, boolean own, String fromType) {
            this.dialog = dialog;
            this.own = own;
            this.fromType = fromType;
        }
    }

    public static Found find(ResourceResolver resolver, Component component) {
        return find(resolver, component, DIALOG);
    }

    public static Found findDesign(ResourceResolver resolver, Component component) {
        return find(resolver, component, DESIGN_DIALOG);
    }

    private static Found find(ResourceResolver resolver, Component component, String nodeName) {
        Resource own = ComponentNodes.own(resolver, component, nodeName);
        if (own != null) {
            return new Found(own, true, component.getResourceType());
        }
        Component current = component.getSuperComponent();
        for (int depth = 0; current != null && depth < MAX_SUPER_TYPE_DEPTH; depth++) {
            Resource dialog = ComponentNodes.own(resolver, current, nodeName);
            if (dialog != null) {
                return new Found(dialog, false, current.getResourceType());
            }
            current = current.getSuperComponent();
        }
        return null;
    }

    private static final class Item {
        final Resource resource;
        final String tab;

        Item(Resource resource, String tab) {
            this.resource = resource;
            this.tab = tab;
        }
    }

    public static List<DialogField> fields(Resource dialog, RunBudget budget) {
        if (dialog == null) {
            return Collections.emptyList();
        }
        List<DialogField> out = new ArrayList<DialogField>();
        Set<String> seen = new HashSet<String>();
        Deque<Item> stack = new ArrayDeque<Item>();
        stack.push(new Item(dialog, ""));
        while (!stack.isEmpty()) {
            Item item = stack.pop();
            Resource n = item.resource;
            budget.checkpoint();
            ValueMap vm = n.getValueMap();
            String name = vm.get("name", "");
            String type = vm.get("sling:resourceType", "");
            boolean helper = HELPER.matcher(name).matches();
            boolean hiddenSystem = type.endsWith("/hidden") && (name.startsWith("./sling:") || name.startsWith("./jcr:"));
            if (name.startsWith("./") && !helper && !hiddenSystem && seen.add(name)) {
                String label = vm.get("fieldLabel", vm.get("jcr:title", name.substring(2)));
                out.add(new DialogField(name, label, type, vm.get("required", false), item.tab, vm.get("fieldDescription", ""), detail(n, vm, type)));
            }
            boolean tabsItems = "items".equals(n.getName()) && n.getParent() != null
                    && n.getParent().getValueMap().get("sling:resourceType", "").endsWith("/tabs");
            List<Resource> kids = new ArrayList<Resource>();
            for (Resource c : n.getChildren()) {
                kids.add(c);
            }
            for (int i = kids.size() - 1; i >= 0; i--) {
                Resource kid = kids.get(i);
                String tab = tabsItems ? kid.getValueMap().get("jcr:title", kid.getName()) : item.tab;
                stack.push(new Item(kid, tab)); // reverse, so fields come out in repository order
            }
        }
        return out;
    }

    /** A number or text property as text. (Asked for as a String, some ValueMap implementations convert numbers oddly.) */
    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    /** A short summary of the choices or limits of a field; empty when there is nothing worth saying. */
    static String detail(Resource field, ValueMap vm, String type) {
        List<String> parts = new ArrayList<String>();
        Resource items = field.getChild("items");
        if (items != null && (type.endsWith("/select") || type.endsWith("/radiogroup") || type.endsWith("/checkbox") || type.endsWith("/colorfield"))) {
            List<String> texts = new ArrayList<String>();
            int total = 0;
            for (Resource option : items.getChildren()) {
                total++;
                if (texts.size() < MAX_OPTIONS) {
                    ValueMap ov = option.getValueMap();
                    String text = ov.get("text", ov.get("jcr:title", ov.get("value", option.getName())));
                    texts.add(text);
                }
            }
            if (total > 0) {
                parts.add("Choices: " + String.join(", ", texts) + (total > texts.size() ? " and " + (total - texts.size()) + " more" : ""));
            }
        }
        if (vm.get("multiple", false)) {
            parts.add("Several allowed");
        }
        String max = text(vm.get("maxlength") != null ? vm.get("maxlength") : vm.get("max"));
        String min = text(vm.get("min"));
        if (!min.isEmpty() || !max.isEmpty()) {
            parts.add((min.isEmpty() ? "" : "min " + min) + (!min.isEmpty() && !max.isEmpty() ? ", " : "") + (max.isEmpty() ? "" : "max " + max));
        }
        String root = vm.get("rootPath", "");
        if (!root.isEmpty() && root.startsWith("/content")) {
            parts.add("Picks from " + root);
        }
        String joined = String.join(". ", parts);
        return joined.length() > MAX_DETAIL ? joined.substring(0, MAX_DETAIL - 1) + "…" : joined;
    }
}
