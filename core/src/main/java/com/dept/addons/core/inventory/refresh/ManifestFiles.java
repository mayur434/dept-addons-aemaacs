package com.dept.addons.core.inventory.refresh;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The part of a manifest that says which data files belong to a snapshot. Read with Gson. */
public final class ManifestFiles {

    private static final Gson GSON = new Gson();

    private static final class Manifest {
        Files files;
    }

    private static final class Files {
        String catalog;
        List<String> details;
        Map<String, String> usage;
    }

    private ManifestFiles() {
    }

    /** The data file names a manifest refers to; empty when the text is missing or not a manifest. */
    public static Set<String> namesIn(String manifestJson) {
        Set<String> names = new HashSet<String>();
        if (manifestJson == null || manifestJson.isEmpty()) {
            return names;
        }
        try {
            Manifest m = GSON.fromJson(manifestJson, Manifest.class);
            if (m == null || m.files == null) {
                return names;
            }
            if (m.files.catalog != null) {
                names.add(m.files.catalog);
            }
            for (String d : m.files.details == null ? new ArrayList<String>() : m.files.details) {
                names.add(d);
            }
            if (m.files.usage != null) {
                names.addAll(m.files.usage.values());
            }
        } catch (JsonParseException e) {
            names.clear();
        }
        return names;
    }
}
