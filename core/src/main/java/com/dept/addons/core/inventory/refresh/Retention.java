package com.dept.addons.core.inventory.refresh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Which files of the snapshot folder to delete after a run. Data files have hash-named files, so an old browser or CDN copy
 * of the manifest can still refer to the previous generation: the current and the previous generation are kept, everything
 * else the add-on wrote is removed. Only names that look like the add-on's own data files are ever deleted.
 */
public final class Retention {

    static final Pattern DATA_FILE = Pattern.compile("(catalog|detail-\\d{2}|usage-[A-Za-z0-9_-]+)\\.[0-9a-f]{16}\\.json");

    private Retention() {
    }

    public static List<String> toDelete(Set<String> existing, Set<String> current, Set<String> previous) {
        List<String> out = new ArrayList<String>();
        for (String name : existing) {
            if (DATA_FILE.matcher(name).matches() && !current.contains(name) && !previous.contains(name)) {
                out.add(name);
            }
        }
        java.util.Collections.sort(out);
        return out;
    }
}
