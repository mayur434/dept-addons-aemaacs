package com.dept.addons.core.inventory.site;

import com.dept.addons.core.inventory.refresh.SnapshotStore;
import com.dept.addons.core.inventory.snapshot.SnapshotBuilder;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.sling.api.resource.ResourceResolver;
import org.osgi.service.component.annotations.Component;

/**
 * Reads the snapshot from the DAM for the library pages, on Author and on Publish, with the resolver of the request (so
 * Publish shows exactly what was published, and a file that is not there is simply not there). The data files are named
 * by the hash of their content, so a parsed snapshot can be kept in memory under the names of its files and is correct for as
 * long as the manifest names the same files; a new snapshot has new names and is read afresh.
 */
@Component(service = SnapshotReader.class)
public class SnapshotReader {

    static final int CACHE_ENTRIES = 3;
    static final int SUPPORTED_MAJOR = 1;
    private static final Gson GSON = new Gson();
    private static final Type DETAIL_SHARD = new TypeToken<Map<String, SnapshotData.Detail>>() { }.getType();
    private static final Type USAGE_FILE = new TypeToken<Map<String, SnapshotData.Usage>>() { }.getType();

    /** The snapshot, or why there is none. */
    public static final class Result {
        public final SnapshotData data;
        public final String problem;

        Result(SnapshotData data, String problem) {
            this.data = data;
            this.problem = problem;
        }
    }

    private final Map<String, SnapshotData> cache = new LinkedHashMap<String, SnapshotData>(8, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, SnapshotData> eldest) {
            return size() > CACHE_ENTRIES;
        }
    };

    public Result read(ResourceResolver resolver) {
        String text = SnapshotStore.read(resolver, SnapshotStore.ROOT + "/" + SnapshotStore.MANIFEST);
        if (text == null) {
            return new Result(null, "The component library has not been generated yet.");
        }
        SnapshotData.Manifest manifest;
        try {
            manifest = GSON.fromJson(text, SnapshotData.Manifest.class);
        } catch (JsonParseException e) {
            return new Result(null, "The component library data could not be read.");
        }
        if (manifest == null || manifest.files == null || manifest.files.catalog.isEmpty()) {
            return new Result(null, "The component library data could not be read.");
        }
        if (majorOf(manifest.schemaVersion) != SUPPORTED_MAJOR) {
            return new Result(null, "The component library data is in a newer format than this version of DEPT Addons understands.");
        }
        String signature = signature(manifest);
        synchronized (cache) {
            SnapshotData cached = cache.get(signature);
            if (cached != null) {
                return new Result(cached, null);
            }
        }
        try {
            SnapshotData data = load(resolver, manifest);
            synchronized (cache) {
                cache.put(signature, data);
            }
            return new Result(data, null);
        } catch (IllegalStateException | JsonParseException e) {
            return new Result(null, "The component library data could not be read: " + e.getMessage());
        }
    }

    /** The pages that use one component, from the usage file of its project; empty when there are none. */
    public SnapshotData.Usage usage(ResourceResolver resolver, SnapshotData data, SnapshotData.Row row) {
        String file = data.manifest.files.usage.get(row.project);
        if (file == null) {
            return new SnapshotData.Usage();
        }
        String text = SnapshotStore.read(resolver, SnapshotStore.ROOT + "/" + file);
        if (text == null) {
            return new SnapshotData.Usage();
        }
        try {
            Map<String, SnapshotData.Usage> all = GSON.fromJson(text, USAGE_FILE);
            SnapshotData.Usage u = all == null ? null : all.get(row.key);
            return u != null ? u : new SnapshotData.Usage();
        } catch (JsonParseException e) {
            return new SnapshotData.Usage();
        }
    }

    private static SnapshotData load(ResourceResolver resolver, SnapshotData.Manifest manifest) {
        String catalogText = SnapshotStore.read(resolver, SnapshotStore.ROOT + "/" + manifest.files.catalog);
        if (catalogText == null) {
            throw new IllegalStateException("the catalog file is missing");
        }
        SnapshotData.Catalog catalog = GSON.fromJson(catalogText, SnapshotData.Catalog.class);
        List<SnapshotData.Row> rows = catalog == null ? new ArrayList<SnapshotData.Row>() : catalog.components;
        Map<String, SnapshotData.Detail> details = new HashMap<String, SnapshotData.Detail>();
        for (String name : manifest.files.details) {
            String shard = SnapshotStore.read(resolver, SnapshotStore.ROOT + "/" + name);
            if (shard == null) {
                throw new IllegalStateException("a detail file is missing");
            }
            Map<String, SnapshotData.Detail> part = GSON.fromJson(shard, DETAIL_SHARD);
            if (part != null) {
                details.putAll(part);
            }
        }
        return new SnapshotData(manifest, rows, details);
    }

    /** The files of the snapshot, which are named by their content: the same names mean the same data. */
    static String signature(SnapshotData.Manifest m) {
        StringBuilder b = new StringBuilder(m.files.catalog);
        for (String d : m.files.details) {
            b.append('|').append(d);
        }
        return SnapshotBuilder.sha256(b.toString());
    }

    static int majorOf(String schemaVersion) {
        try {
            return Integer.parseInt(schemaVersion.split("\\.")[0]);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
