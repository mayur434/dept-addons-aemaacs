package com.dept.addons.core.inventory.scan;

import com.dept.addons.core.inventory.snapshot.DialogField;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Finds a component's author dialog and lists the fields an author can configure. Ported from the extension's live
 * repository Java: the component's own {@code _cq_dialog} or {@code cq:dialog}, otherwise the one it inherits through
 * {@code sling:resourceSuperType} (a proxy of a Core Component usually has none of its own), following at most six
 * super types. Fields are the dialog nodes named {@code ./something}; helper fields ({@code ./title@Delete}) and hidden
 * {@code ./sling:*} and {@code ./jcr:*} fields are plumbing and are skipped. Default values are never read.
 */
public final class DialogReader {

    static final int MAX_SUPER_TYPE_DEPTH = 6;
    private static final Pattern HELPER = Pattern.compile(".*@(Delete|TypeHint|DefaultValue|ValueFrom|MoveFrom|CopyFrom|IgnoreBlanks)$");

    private DialogReader() {
    }

    /** The dialog node and whether it is the component's own; null when there is none. */
    public static final class Found {
        public final RepoNode dialog;
        public final boolean own;

        Found(RepoNode dialog, boolean own) {
            this.dialog = dialog;
            this.own = own;
        }
    }

    public static Found find(Repo repo, RepoNode component) {
        RepoNode own = ownDialog(component);
        if (own != null) {
            return new Found(own, true);
        }
        RepoNode current = component;
        for (int depth = 0; depth < MAX_SUPER_TYPE_DEPTH; depth++) {
            String superType = current.string("sling:resourceSuperType");
            if (superType == null || superType.isEmpty()) {
                return null;
            }
            RepoNode parent = superType.startsWith("/") ? repo.get(superType) : repo.get("/apps/" + superType);
            if (parent == null && !superType.startsWith("/")) {
                parent = repo.get("/libs/" + superType);
            }
            if (parent == null) {
                return null;
            }
            RepoNode dialog = ownDialog(parent);
            if (dialog != null) {
                return new Found(dialog, false);
            }
            current = parent;
        }
        return null;
    }

    private static RepoNode ownDialog(RepoNode component) {
        RepoNode d = component.child("_cq_dialog");
        return d != null ? d : component.child("cq:dialog");
    }

    public static List<DialogField> fields(RepoNode dialog, RunBudget budget) {
        if (dialog == null) {
            return Collections.emptyList();
        }
        List<DialogField> out = new ArrayList<DialogField>();
        Set<String> seen = new HashSet<String>();
        Deque<RepoNode> stack = new ArrayDeque<RepoNode>();
        stack.push(dialog);
        while (!stack.isEmpty()) {
            RepoNode n = stack.pop();
            budget.checkpoint();
            String name = orEmpty(n.string("name"));
            String type = orEmpty(n.string("sling:resourceType"));
            boolean helper = HELPER.matcher(name).matches();
            boolean hiddenSystem = type.endsWith("/hidden") && (name.startsWith("./sling:") || name.startsWith("./jcr:"));
            if (name.startsWith("./") && !helper && !hiddenSystem && seen.add(name)) {
                String label = n.string("fieldLabel");
                if (label == null) {
                    label = n.string("jcr:title");
                }
                if (label == null) {
                    label = name.substring(2);
                }
                out.add(new DialogField(name, label, type, n.bool("required")));
            }
            List<RepoNode> kids = new ArrayList<RepoNode>();
            for (RepoNode c : n.children()) {
                kids.add(c);
            }
            for (int i = kids.size() - 1; i >= 0; i--) {
                stack.push(kids.get(i)); // reverse, so fields come out in repository order
            }
        }
        return out;
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }
}
