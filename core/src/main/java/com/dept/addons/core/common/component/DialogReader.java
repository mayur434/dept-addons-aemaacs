package com.dept.addons.core.common.component;

import com.day.cq.wcm.api.components.Component;
import com.dept.addons.core.common.run.RunBudget;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
 * and a short summary of its choices or limits. Default values are only the ones the dialog definition ships with; nothing an author entered is read.
 */
public final class DialogReader {

    static final int MAX_SUPER_TYPE_DEPTH = 6;
    static final String DIALOG = "cq:dialog";
    static final String DESIGN_DIALOG = "cq:design_dialog";
    static final int MAX_OPTIONS = 30;
    static final int MAX_DETAIL = 200;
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
        // pass 1: every node in repository order, with its tab
        List<Item> nodes = new ArrayList<Item>();
        Deque<Item> stack = new ArrayDeque<Item>();
        stack.push(new Item(dialog, ""));
        while (!stack.isEmpty()) {
            Item item = stack.pop();
            budget.checkpoint();
            nodes.add(item);
            Resource n = item.resource;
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
        // the hidden helper fields name the data type (./x@TypeHint) and a default for unchecked boxes (./x@DefaultValue)
        Map<String, String> typeHints = new HashMap<String, String>();
        Map<String, String> defaultHints = new HashMap<String, String>();
        for (Item item : nodes) {
            ValueMap vm = item.resource.getValueMap();
            String name = vm.get("name", "");
            if (name.endsWith("@TypeHint")) {
                typeHints.put(name.substring(0, name.length() - "@TypeHint".length()), text(vm.get("value")));
            } else if (name.endsWith("@DefaultValue")) {
                defaultHints.put(name.substring(0, name.length() - "@DefaultValue".length()), text(vm.get("value")));
            }
        }
        // pass 2: the fields
        List<DialogField> out = new ArrayList<DialogField>();
        Set<String> seen = new HashSet<String>();
        for (Item item : nodes) {
            Resource n = item.resource;
            ValueMap vm = n.getValueMap();
            String name = vm.get("name", "");
            String type = vm.get("sling:resourceType", "");
            boolean helper = HELPER.matcher(name).matches();
            boolean hiddenSystem = type.endsWith("/hidden") && (name.startsWith("./sling:") || name.startsWith("./jcr:"));
            if (name.startsWith("./") && !helper && !hiddenSystem && seen.add(name)) {
                out.add(field(n, vm, name, type, item.tab, typeHints.get(name), defaultHints.get(name)));
            }
        }
        return out;
    }

    private static DialogField field(Resource n, ValueMap vm, String name, String type, String tab, String hint, String defaultHint) {
        String kind = type.substring(type.lastIndexOf('/') + 1);
        boolean multiple = vm.get("multiple", false);
        List<DialogField.Option> options = options(n, kind);
        String label = vm.get("fieldLabel", vm.get("jcr:title", name.substring(2)));
        String dataType = hint != null && !hint.isEmpty() ? hint : inferred(kind, multiple);
        String defaultValue = defaultValue(vm, kind, options, defaultHint);
        return new DialogField(name, label, type, vm.get("required", false), tab, vm.get("fieldDescription", ""), dataType,
                hint != null && !hint.isEmpty(), cap(defaultValue), cap(validation(n, vm)), vm.get("emptyText", ""), limits(n, vm, kind), multiple, options);
    }

    /** What a field of this kind normally stores, when the dialog does not say. */
    static String inferred(String kind, boolean multiple) {
        String base;
        if (kind.equals("numberfield")) {
            base = "Long";
        } else if (kind.equals("checkbox") || kind.equals("switch")) {
            base = "Boolean";
        } else if (kind.equals("datepicker")) {
            base = "Date";
        } else {
            base = "String";
        }
        boolean list = multiple || kind.equals("multifield") || kind.equals("checkboxgroup") || kind.equals("tagfield");
        return list ? base + "[]" : base;
    }

    private static String defaultValue(ValueMap vm, String kind, List<DialogField.Option> options, String defaultHint) {
        if (kind.equals("checkbox") || kind.equals("switch")) {
            return vm.get("checked", false) ? "Checked" : "";
        }
        if (!options.isEmpty()) {
            List<String> selected = new ArrayList<String>();
            for (DialogField.Option o : options) {
                if (o.selected) {
                    selected.add(o.text.equals(o.value) || o.value.isEmpty() ? o.text : o.text + " (" + o.value + ")");
                }
            }
            if (!selected.isEmpty()) {
                return String.join(", ", selected);
            }
        }
        String value = text(vm.get("value"));
        if (value.isEmpty() && defaultHint != null) {
            return defaultHint;
        }
        return value;
    }

    /** Validators and patterns: the {@code validation} property and any property or {@code granite:data} entry that names a regex or pattern. */
    static String validation(Resource field, ValueMap vm) {
        List<String> parts = new ArrayList<String>();
        collectValidation(vm, parts);
        Resource data = field.getChild("granite:data");
        if (data != null) {
            collectValidation(data.getValueMap(), parts);
        }
        return String.join("; ", parts);
    }

    private static void collectValidation(ValueMap vm, List<String> parts) {
        for (Map.Entry<String, Object> e : new java.util.TreeMap<String, Object>(vm).entrySet()) {
            String key = e.getKey();
            String lower = key.toLowerCase(java.util.Locale.ROOT);
            if (lower.equals("validation") || lower.contains("regex") || lower.contains("pattern")) {
                Object v = e.getValue();
                String value = v instanceof Object[] ? joined((Object[]) v) : text(v);
                if (!value.isEmpty()) {
                    parts.add((lower.equals("validation") ? "validator " : key + " ") + value);
                }
            }
        }
    }

    private static List<DialogField.Option> options(Resource field, String kind) {
        List<DialogField.Option> out = new ArrayList<DialogField.Option>();
        Resource items = field.getChild("items");
        if (items == null || !(kind.equals("select") || kind.equals("radiogroup") || kind.equals("checkboxgroup"))) {
            return out;
        }
        for (Resource option : items.getChildren()) {
            if (out.size() >= MAX_OPTIONS) {
                break;
            }
            ValueMap ov = option.getValueMap();
            String value = text(ov.get("value"));
            String text = ov.get("text", ov.get("jcr:title", value.isEmpty() ? option.getName() : value));
            out.add(new DialogField.Option(text, value, ov.get("selected", false) || ov.get("checked", false)));
        }
        return out;
    }

    /** Minimum, maximum, length, step and the folder a picker starts in. */
    static String limits(Resource field, ValueMap vm, String kind) {
        List<String> parts = new ArrayList<String>();
        String min = text(vm.get("min"));
        String max = text(vm.get("max"));
        if (!min.isEmpty() || !max.isEmpty()) {
            parts.add((min.isEmpty() ? "" : "Minimum " + min) + (!min.isEmpty() && !max.isEmpty() ? ", " : "") + (max.isEmpty() ? "" : "maximum " + max));
        }
        String length = text(vm.get("maxlength"));
        if (!length.isEmpty()) {
            parts.add("Up to " + length + " characters");
        }
        String step = text(vm.get("step"));
        if (!step.isEmpty()) {
            parts.add("Step " + step);
        }
        String root = text(vm.get("rootPath"));
        if (!root.isEmpty() && root.startsWith("/content")) {
            parts.add("Picks from " + root);
        }
        if (field.getChild("datasource") != null && (kind.equals("select") || kind.equals("radiogroup") || kind.equals("checkboxgroup") || kind.equals("autocomplete"))) {
            parts.add("Choices come from a data source");
        }
        return String.join(". ", parts);
    }

    private static String joined(Object[] values) {
        StringBuilder out = new StringBuilder();
        for (Object o : values) {
            out.append(out.length() == 0 ? "" : ", ").append(o);
        }
        return out.toString();
    }

    private static String cap(String s) {
        return s.length() > MAX_DETAIL ? s.substring(0, MAX_DETAIL - 1) + "…" : s;
    }

    /** A number or text property as text. (Asked for as a String, some ValueMap implementations convert numbers oddly.) */
    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
