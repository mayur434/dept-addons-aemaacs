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
import org.apache.sling.api.resource.ValueMap;

/**
 * Finds a component's author dialog and lists the fields an author can configure. The component and its super components
 * come from the AEM {@link Component} API, which follows {@code sling:resourceSuperType} through the search path; what the
 * API does not give is the content of a Granite dialog, so the fields are read from the dialog's resources: the nodes named
 * {@code ./something}, without the helper fields ({@code ./title@Delete}) and the hidden {@code ./sling:*} and
 * {@code ./jcr:*} fields. Default values are never read.
 */
public final class DialogReader {

    static final int MAX_SUPER_TYPE_DEPTH = 6;
    static final String DIALOG = "cq:dialog";
    private static final Pattern HELPER = Pattern.compile(".*@(Delete|TypeHint|DefaultValue|ValueFrom|MoveFrom|CopyFrom|IgnoreBlanks)$");

    private DialogReader() {
    }

    /** The dialog resource and whether it is the component's own; null when there is none. */
    public static final class Found {
        public final Resource dialog;
        public final boolean own;

        Found(Resource dialog, boolean own) {
            this.dialog = dialog;
            this.own = own;
        }
    }

    public static Found find(Component component) {
        Resource own = component.getLocalResource(DIALOG);
        if (own != null) {
            return new Found(own, true);
        }
        Component current = component.getSuperComponent();
        for (int depth = 0; current != null && depth < MAX_SUPER_TYPE_DEPTH; depth++) {
            Resource dialog = current.getLocalResource(DIALOG);
            if (dialog != null) {
                return new Found(dialog, false);
            }
            current = current.getSuperComponent();
        }
        return null;
    }

    public static List<DialogField> fields(Resource dialog, RunBudget budget) {
        if (dialog == null) {
            return Collections.emptyList();
        }
        List<DialogField> out = new ArrayList<DialogField>();
        Set<String> seen = new HashSet<String>();
        Deque<Resource> stack = new ArrayDeque<Resource>();
        stack.push(dialog);
        while (!stack.isEmpty()) {
            Resource n = stack.pop();
            budget.checkpoint();
            ValueMap vm = n.getValueMap();
            String name = vm.get("name", "");
            String type = vm.get("sling:resourceType", "");
            boolean helper = HELPER.matcher(name).matches();
            boolean hiddenSystem = type.endsWith("/hidden") && (name.startsWith("./sling:") || name.startsWith("./jcr:"));
            if (name.startsWith("./") && !helper && !hiddenSystem && seen.add(name)) {
                String label = vm.get("fieldLabel", vm.get("jcr:title", name.substring(2)));
                out.add(new DialogField(name, label, type, vm.get("required", false)));
            }
            List<Resource> kids = new ArrayList<Resource>();
            for (Resource c : n.getChildren()) {
                kids.add(c);
            }
            for (int i = kids.size() - 1; i >= 0; i--) {
                stack.push(kids.get(i)); // reverse, so fields come out in repository order
            }
        }
        return out;
    }
}
