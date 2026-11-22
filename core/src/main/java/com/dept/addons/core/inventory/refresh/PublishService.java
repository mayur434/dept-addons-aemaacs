package com.dept.addons.core.inventory.refresh;

import com.day.cq.replication.ReplicationActionType;
import com.day.cq.replication.ReplicationException;
import com.day.cq.replication.ReplicationStatus;
import com.day.cq.replication.Replicator;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.jcr.Session;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * Publishes and unpublishes the library through the standard replication API. Publishing activates, in this order, the
 * data files of the current snapshot that are not yet on Publish, the library page when it is not yet there (later page
 * edits are the authors' to publish), and last the manifest. Unpublishing deactivates whatever is activated. It acts on
 * what the repository says is activated ({@link ReplicationStatus}), so repeating it changes nothing.
 */
public final class PublishService {

    private final Replicator replicator;

    public PublishService(Replicator replicator) {
        this.replicator = replicator;
    }

    /** Takes the library to Publish; returns the paths activated. */
    public List<String> publish(ResourceResolver resolver, String pagePath, Set<String> currentDataFiles) throws ReplicationException {
        Session session = resolver.adaptTo(Session.class);
        List<String> done = new ArrayList<String>();
        for (String name : currentDataFiles) {
            activateIfNeeded(resolver, session, SnapshotStore.ROOT + "/" + name, done);
        }
        activateIfNeeded(resolver, session, pagePath, done);
        // the manifest changes with every run, so it is always sent, and always last
        String manifest = SnapshotStore.ROOT + "/" + SnapshotStore.MANIFEST;
        replicator.replicate(session, ReplicationActionType.ACTIVATE, manifest);
        done.add(manifest);
        return done;
    }

    /** Takes everything of the library off Publish; returns the paths deactivated. */
    public List<String> unpublish(ResourceResolver resolver, String pagePath) throws ReplicationException {
        Session session = resolver.adaptTo(Session.class);
        List<String> done = new ArrayList<String>();
        // the manifest first: once it is gone nothing on Publish points at the data files any more
        deactivateIfActivated(resolver, session, SnapshotStore.ROOT + "/" + SnapshotStore.MANIFEST, done);
        deactivateIfActivated(resolver, session, pagePath, done);
        Resource folder = resolver.getResource(SnapshotStore.ROOT);
        if (folder != null) {
            List<String> names = new ArrayList<String>();
            for (Resource c : folder.getChildren()) {
                names.add(c.getPath());
            }
            for (String path : names) {
                deactivateIfActivated(resolver, session, path, done);
            }
        }
        return done;
    }

    /** Takes a file off Publish when it is there; used before an old data file is deleted. */
    public void retire(ResourceResolver resolver, String path) throws ReplicationException {
        deactivateIfActivated(resolver, session(resolver), path, new ArrayList<String>());
    }

    public static boolean isActivated(ResourceResolver resolver, String path) {
        Resource r = resolver.getResource(path);
        ReplicationStatus status = r == null ? null : r.adaptTo(ReplicationStatus.class);
        return status != null && status.isActivated();
    }

    private void activateIfNeeded(ResourceResolver resolver, Session session, String path, List<String> done) throws ReplicationException {
        if (resolver.getResource(path) != null && !isActivated(resolver, path)) {
            replicator.replicate(session, ReplicationActionType.ACTIVATE, path);
            done.add(path);
        }
    }

    private void deactivateIfActivated(ResourceResolver resolver, Session session, String path, List<String> done) throws ReplicationException {
        if (resolver.getResource(path) != null && isActivated(resolver, path)) {
            replicator.replicate(session, ReplicationActionType.DEACTIVATE, path);
            done.add(path);
        }
    }

    private static Session session(ResourceResolver resolver) {
        return resolver.adaptTo(Session.class);
    }
}
