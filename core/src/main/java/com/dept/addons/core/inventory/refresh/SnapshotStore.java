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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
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
 * Keeps the snapshot files in the DAM, through {@code AssetManager} (the way the Phase 0 probe wrote and published them on
 * both platforms). Order matters and is the point of the format: new hash-named data files first, then the previous
 * manifest is kept as {@code manifest.previous.json}, then {@code manifest.json}, which is the only file a reader starts
 * from, last. Files of older generations are then removed ({@link Retention}).
 */
public final class SnapshotStore {

    public static final String ROOT = "/content/dam/dept-addons/component-library";
    public static final String MANIFEST = "manifest.json";
    public static final String PREVIOUS = "manifest.previous.json";
    private static final String JSON = "application/json";
    private static final Logger LOG = LoggerFactory.getLogger(SnapshotStore.class);

    private SnapshotStore() {
    }

    /**
     * Writes the snapshot. {@code beforeDelete} is called once with the paths of all old files just before they are deleted, so
     * the caller can take them off Publish first (one bulk call).
     *
     * @return the paths of the files written (new data files, then the manifest)
     */
    public static List<String> write(ResourceResolver resolver, SnapshotFiles files, Consumer<List<String>> beforeDelete)
            throws RepositoryException, PersistenceException {
        Resource folder = ResourceUtil.getOrCreateResource(resolver, ROOT, "sling:OrderedFolder", "sling:OrderedFolder", true);
        List<String> written = new ArrayList<String>();
        for (Map.Entry<String, byte[]> f : files.dataFiles().entrySet()) {
            if (folder.getChild(f.getKey()) == null) { // hash-named: an existing file is already the right content
                put(resolver, ROOT + "/" + f.getKey(), f.getValue());
                written.add(ROOT + "/" + f.getKey());
            }
        }
        String previousManifest = read(resolver, ROOT + "/" + MANIFEST);
        if (previousManifest != null) {
            put(resolver, ROOT + "/" + PREVIOUS, previousManifest.getBytes(StandardCharsets.UTF_8));
        }
        put(resolver, ROOT + "/" + MANIFEST, files.manifest());
        written.add(ROOT + "/" + MANIFEST);

        Set<String> existing = new LinkedHashSet<String>();
        Resource refreshed = resolver.getResource(ROOT);
        if (refreshed != null) {
            for (Resource c : refreshed.getChildren()) {
                existing.add(c.getName());
            }
        }
        Set<String> current = ManifestFiles.namesIn(new String(files.manifest(), StandardCharsets.UTF_8));
        List<Resource> old = new ArrayList<Resource>();
        List<String> oldPaths = new ArrayList<String>();
        for (String name : Retention.toDelete(existing, current, ManifestFiles.namesIn(previousManifest))) {
            Resource r = resolver.getResource(ROOT + "/" + name);
            if (r != null) {
                old.add(r);
                oldPaths.add(r.getPath());
            }
        }
        if (!oldPaths.isEmpty()) {
            beforeDelete.accept(oldPaths);
            for (Resource r : old) {
                resolver.delete(r);
            }
        }
        resolver.commit();
        LOG.info("Snapshot written: {} file(s) new, manifest {}", written.size() - 1, MANIFEST);
        return written;
    }

    /** The file names (not paths) of the current generation, from the manifest in the DAM; empty when there is none. */
    public static Set<String> currentNames(ResourceResolver resolver) {
        return ManifestFiles.namesIn(read(resolver, ROOT + "/" + MANIFEST));
    }

    private static void put(ResourceResolver resolver, String path, byte[] bytes) throws RepositoryException {
        Session session = resolver.adaptTo(Session.class);
        AssetManager assets = resolver.adaptTo(AssetManager.class);
        Binary binary = session.getValueFactory().createBinary(new ByteArrayInputStream(bytes));
        try {
            assets.createOrUpdateAsset(path, binary, JSON, true);
        } finally {
            binary.dispose();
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
