package com.dept.addons.core.inventory.scan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

/** Roots can overlap (/content/acme and /content/acme/en). Walking both would read the inner one twice. */
public final class Roots {

    private Roots() {
    }

    /** Sorted, without duplicates and without any root that lies inside another. */
    public static List<String> minimise(List<String> roots) {
        List<String> out = new ArrayList<String>();
        for (String r : new TreeSet<String>(roots)) {
            boolean inside = false;
            for (String kept : out) {
                if (r.equals(kept) || r.startsWith(kept + "/")) {
                    inside = true;
                    break;
                }
            }
            if (!inside) {
                out.add(r);
            }
        }
        return Collections.unmodifiableList(out);
    }
}
