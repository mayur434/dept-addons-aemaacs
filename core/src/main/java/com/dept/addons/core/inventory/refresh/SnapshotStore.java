package com.dept.addons.core.inventory.refresh;

import com.day.cq.dam.api.Asset;
import com.day.cq.dam.api.AssetManager;
import com.day.cq.dam.api.Rendition;
import com.dept.addons.core.inventory.snapshot.SnapshotFiles;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import javax.jcr.Binary;
import javax.jcr.RepositoryException;
import javax.jcr.Session;
import org.apache.commons.io.IOUtils;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps the library files in the DAM, through {@code AssetManager} (the way the Phase 0 probe wrote and published them on both
 * platforms). There is one library: {@code library.json} and one {@code usage-<project>.json} per project, each with a fixed
 * name that the next run overwrites. The usage files are written first and {@code library.json} last, so the library never
 * names a usage file that is not there. A usage file whose project is no longer part of the library is removed, after it has
 * been taken off Publish.
 */
public final class SnapshotStore {

    public static final String ROOT = "/content/dam/dept-addons/component-library";
    public static final String LIBRARY = SnapshotFiles.LIBRARY_NAME;
    private static final Pattern USAGE_FILE = Pattern.compile("usage-[A-Za-z0-9_.-]+\\.json");
    private static final String JSON = "application/json";
    /** Observation user data that the asset launchers of AEM 6.5 and of the Cloud Service SDK exclude. */
    static final String NO_ASSET_PROCESSING = "changedByPageManagerCopy";
    private static final Logger LOG = LoggerFactory.getLogger(SnapshotStore.class);

    private SnapshotStore() {
    }

    /**
     * Writes the library. A usage file whose content is unchanged is not written again. {@code beforeDelete} is called once with the
     * paths of the usage files that are no longer needed, just before they are deleted, so the caller can take them off Publish.
     *
     * @return the paths of the files written, the library last
     */
    public static List<String> write(ResourceResolver resolver, SnapshotFiles files, Consumer<List<String>> beforeDelete)
            throws RepositoryException, PersistenceException {
        ResourceUtil.getOrCreateResource(resolver, ROOT, "sling:OrderedFolder", "sling:OrderedFolder", true);
        List<String> written = new ArrayList<String>();
        for (Map.Entry<String, byte[]> f : files.usageFiles().entrySet()) {
            String path = ROOT + "/" + f.getKey();
            String current = read(resolver, path);
            if (current == null || !Arrays.equals(current.getBytes(StandardCharsets.UTF_8), f.getValue())) {
                put(resolver, path, f.getValue());
                written.add(path);
            }
        }
        put(resolver, ROOT + "/" + LIBRARY, files.library());
        written.add(ROOT + "/" + LIBRARY);

        List<Resource> stale = new ArrayList<Resource>();
        List<String> stalePaths = new ArrayList<String>();
        Resource folder = resolver.getResource(ROOT);
        if (folder != null) {
            for (Resource c : folder.getChildren()) {
                if (USAGE_FILE.matcher(c.getName()).matches() && !files.usageFiles().containsKey(c.getName())) {
                    stale.add(c);
                    stalePaths.add(c.getPath());
                }
            }
        }
        if (!stalePaths.isEmpty()) {
            beforeDelete.accept(stalePaths);
            for (Resource r : stale) {
                resolver.delete(r);
            }
        }
        resolver.commit();
        LOG.info("Library written: {} file(s) changed, {} usage file(s) removed", written.size(), stalePaths.size());
        return written;
    }

    /** The paths of the usage files that are there now. */
    public static List<String> usagePaths(ResourceResolver resolver) {
        List<String> out = new ArrayList<String>();
        Resource folder = resolver.getResource(ROOT);
        if (folder != null) {
            for (Resource c : folder.getChildren()) {
                if (USAGE_FILE.matcher(c.getName()).matches()) {
                    out.add(c.getPath());
                }
            }
        }
        return out;
    }

    /**
     * A value that changes when the file at {@code path} is replaced: its modification time and the size of its original. Null when
     * there is no such asset. The reader uses it to know whether what it parsed last time is still the file.
     */
    public static String stamp(ResourceResolver resolver, String path) {
        Resource resource = resolver.getResource(path);
        Asset asset = resource == null ? null : resource.adaptTo(Asset.class);
        Rendition original = asset == null ? null : asset.getOriginal();
        return original == null ? null : asset.getLastModified() + ":" + original.getSize();
    }

    private static void put(ResourceResolver resolver, String path, byte[] bytes) throws RepositoryException {
        Session session = resolver.adaptTo(Session.class);
        AssetManager assets = resolver.adaptTo(AssetManager.class);
        Binary binary = session.getValueFactory().createBinary(new ByteArrayInputStream(bytes));
        try {
            // The library files are data, not pictures: they need no thumbnail, rendition or metadata extraction. Without this marker the
            // platform runs its asset processing for every write, which fails to make a thumbnail of a JSON file and logs several
            // warnings each time (and sends a "workflow completed" mail where one is set up). The marker is the one the platform's own
            // asset launchers already leave out (create and modify), and it applies to the next save only, so it is set before each write.
            markNoAssetProcessing(session);
            assets.createOrUpdateAsset(path, binary, JSON, true);
        } finally {
            binary.dispose();
        }
    }

    /** Not being able to set the marker only means the platform processes the file, as it would have before; the write goes on. */
    private static void markNoAssetProcessing(Session session) {
        try {
            session.getWorkspace().getObservationManager().setUserData(NO_ASSET_PROCESSING);
        } catch (RepositoryException | RuntimeException e) {
            LOG.debug("Could not mark the write as needing no asset processing", e);
        }
    }

    /** The text of an asset's original, or null when there is no such asset. */
    public static String read(ResourceResolver resolver, String path) {
        Resource resource = resolver.getResource(path);
        Asset asset = resource == null ? null : resource.adaptTo(Asset.class);
        Rendition original = asset == null ? null : asset.getOriginal();
        if (original == null) {
            return null;
        }
        try (InputStream in = original.getStream()) {
            return IOUtils.toString(in, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.warn("Could not read {}", path, e);
            return null;
        }
    }
}
