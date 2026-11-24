package com.dept.addons.core.inventory.site;

import com.dept.addons.core.inventory.refresh.SnapshotStore;
import com.dept.addons.core.inventory.snapshot.SnapshotBuilder;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.util.Map;
import org.apache.sling.api.resource.ResourceResolver;
import org.osgi.service.component.annotations.Component;

/**
 * Reads the library from the DAM for the library pages, on Author and on Publish, with the resolver of the request (so Publish
 * shows exactly what was published, and a file that is not there is simply not there). {@code library.json} is overwritten by every
 * run, so the parsed library is kept in memory together with the file's {@link SnapshotStore#stamp stamp}; it is used while the
 * stamp is unchanged and for at most {@value #MAX_AGE_MILLIS} ms, and read again after that.
 */
@Component(service = SnapshotReader.class)
public class SnapshotReader {

    static final int SUPPORTED_MAJOR = 1;
    /** An upper bound on how long a parsed library is trusted, in case a platform does not change the stamp when it replaces the file. */
    static final long MAX_AGE_MILLIS = 5 * 60_000L;
    private static final Gson GSON = new Gson();
    private static final Type USAGE_FILE = new TypeToken<Map<String, SnapshotData.Usage>>() { }.getType();
    private static final String LIBRARY_PATH = SnapshotStore.ROOT + "/" + SnapshotStore.LIBRARY;

    /** The library, or why there is none. */
    public static final class Result {
        public final SnapshotData data;
        public final String problem;

        Result(SnapshotData data, String problem) {
            this.data = data;
            this.problem = problem;
        }
    }

    private static final class Cached {
        final String stamp;
        final long at;
        final SnapshotData data;

        Cached(String stamp, long at, SnapshotData data) {
            this.stamp = stamp;
            this.at = at;
            this.data = data;
        }
    }

    private volatile Cached cached;

    public Result read(ResourceResolver resolver) {
        return read(resolver, System.currentTimeMillis());
    }

    Result read(ResourceResolver resolver, long now) {
        String stamp = SnapshotStore.stamp(resolver, LIBRARY_PATH);
        if (stamp == null) {
            return new Result(null, "The component library has not been generated yet.");
        }
        Cached c = cached;
        if (c != null && c.stamp.equals(stamp) && now - c.at < MAX_AGE_MILLIS) {
            return new Result(c.data, null);
        }
        String text = SnapshotStore.read(resolver, LIBRARY_PATH);
        if (text == null) {
            return new Result(null, "The component library has not been generated yet.");
        }
        SnapshotData.Document doc;
        try {
            doc = GSON.fromJson(text, SnapshotData.Document.class);
        } catch (JsonParseException e) {
            return new Result(null, "The component library data could not be read.");
        }
        if (doc == null || doc.components == null || doc.library == null || doc.projects == null) {
            return new Result(null, "The component library data could not be read.");
        }
        if (majorOf(doc.schemaVersion) != SUPPORTED_MAJOR) {
            return new Result(null, "The component library data is in a newer format than this version of DEPT Addons understands.");
        }
        SnapshotData data = new SnapshotData(doc);
        cached = new Cached(stamp, now, data);
        return new Result(data, null);
    }

    /** The pages that use one component, from the usage file of its project; empty when there are none. */
    public SnapshotData.Usage usage(ResourceResolver resolver, SnapshotData data, SnapshotData.Component component) {
        String text = SnapshotStore.read(resolver, SnapshotStore.ROOT + "/" + SnapshotBuilder.usageFileName(component.project));
        if (text == null) {
            return new SnapshotData.Usage();
        }
        try {
            Map<String, SnapshotData.Usage> all = GSON.fromJson(text, USAGE_FILE);
            SnapshotData.Usage u = all == null ? null : all.get(component.key);
            return u != null ? u : new SnapshotData.Usage();
        } catch (JsonParseException e) {
            return new SnapshotData.Usage();
        }
    }

    static int majorOf(String schemaVersion) {
        try {
            return Integer.parseInt(schemaVersion.split("\\.")[0]);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
