package com.dept.addons.core.inventory.site;

import com.day.cq.dam.api.Asset;
import com.day.cq.dam.api.Rendition;
import com.day.cq.replication.ReplicationException;
import com.day.cq.replication.ReplicationStatus;
import com.day.cq.replication.Replicator;
import com.dept.addons.core.inventory.scan.ImageSelection;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.jcr.Session;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads a component's images and README from the DAM with the resolver of the request. On Publish whatever the visitor can
 * read is published, so nothing is checked. On Author the page also says which of the files is not published yet (the
 * replication status of the few files of one component, read with {@link Replicator#getReplicationStatus}).
 */
public final class RepositoryAssets implements AssetSource {

    public static final int MAX_README_BYTES = 256 * 1024;
    private static final Logger LOG = LoggerFactory.getLogger(RepositoryAssets.class);

    private final ResourceResolver resolver;
    private final List<String> thumbnailNames;
    private final boolean author;
    private final Replicator replicator;

    /** @param replicator only used on Author, may be null */
    public RepositoryAssets(ResourceResolver resolver, List<String> thumbnailNames, boolean author, Replicator replicator) {
        this.resolver = resolver;
        this.thumbnailNames = thumbnailNames;
        this.author = author;
        this.replicator = replicator;
    }

    @Override
    public Images images(SnapshotData.ProjectState project, String componentName) {
        Resource folder = folder(project, componentName);
        if (folder == null) {
            return Images.NONE;
        }
        List<String> names = new ArrayList<String>();
        for (Resource child : folder.getChildren()) {
            names.add(child.getName());
        }
        ImageSelection selection = ImageSelection.of(names, thumbnailNames);
        List<Layout> layouts = new ArrayList<Layout>();
        for (ImageSelection.Image image : selection.gallery) {
            String path = folder.getPath() + "/" + image.name;
            layouts.add(new Layout(image.name, path, image.type, isUnpublished(path)));
        }
        return new Images(selection.thumbnail == null ? null : folder.getPath() + "/" + selection.thumbnail, layouts);
    }

    @Override
    public Readme readme(SnapshotData.ProjectState project, String componentName) {
        Resource folder = folder(project, componentName);
        Resource file = folder == null ? null : folder.getChild("README.md");
        Asset asset = file == null ? null : file.adaptTo(Asset.class);
        Rendition original = asset == null ? null : asset.getOriginal();
        if (original == null) {
            return null;
        }
        try (InputStream in = original.getStream()) {
            return new Readme(readCapped(in), isUnpublished(file.getPath()));
        } catch (IOException e) {
            LOG.warn("Could not read the README of {}", componentName, e);
            return null;
        }
    }

    private Resource folder(SnapshotData.ProjectState project, String componentName) {
        if (project == null || project.assetRoot.isEmpty()) {
            return null;
        }
        return resolver.getResource(project.assetRoot + "/" + componentName);
    }

    /** Author only: a file is unpublished when the replication status says it is not activated. */
    private boolean isUnpublished(String path) {
        if (!author || replicator == null) {
            return false;
        }
        try {
            ReplicationStatus status = replicator.getReplicationStatus(resolver.adaptTo(Session.class), path);
            return status == null || !status.isActivated();
        } catch (RuntimeException e) {
            LOG.debug("No replication status for {}", path, e);
            return false;
        }
    }

    /** At most {@value #MAX_README_BYTES} bytes, as the extension did, so one huge file cannot fill a page. */
    static String readCapped(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int read;
        while (out.size() < MAX_README_BYTES && (read = in.read(buf, 0, Math.min(buf.length, MAX_README_BYTES - out.size()))) != -1) {
            out.write(buf, 0, read);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
