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
 * Publishes and unpublishes the library through the replication API ({@link Replicator}). Publishing activates, in this order,
 * the data files of the current snapshot that are not yet on Publish (one bulk call, at most {@value #BATCH} paths each, the
 * size Adobe recommends for a transactional guarantee), the library page when it is not yet there (later page edits are the
 * authors' to publish), and last the manifest. Unpublishing deactivates whatever is activated, manifest first. What is
 * activated is read with {@link Replicator#getReplicationStatus}, so repeating a call changes nothing.
 *
 * <p>The replication calls return when the request is queued, not when Publish has the content.
 */
public final class PublishService {

    static final int BATCH = 100;

    private final Replicator replicator;

    public PublishService(Replicator replicator) {
        this.replicator = replicator;
    }

    /** Takes the library to Publish; returns the paths queued. */
    public List<String> publish(ResourceResolver resolver, String pagePath, Set<String> currentDataFiles) throws ReplicationException {
        Session session = resolver.adaptTo(Session.class);
        List<String> done = new ArrayList<String>();
        List<String> data = new ArrayList<String>();
        for (String name : currentDataFiles) {
            data.add(SnapshotStore.ROOT + "/" + name);
        }
        done.addAll(replicate(resolver, session, ReplicationActionType.ACTIVATE, notActivated(resolver, session, data)));
        done.addAll(replicate(resolver, session, ReplicationActionType.ACTIVATE, notActivated(resolver, session, one(pagePath))));
        // the manifest changes with every run, so it is always sent, and always last
        String manifest = SnapshotStore.ROOT + "/" + SnapshotStore.MANIFEST;
        replicator.replicate(session, ReplicationActionType.ACTIVATE, manifest);
        done.add(manifest);
        return done;
    }

    /** Takes everything of the library off Publish; returns the paths queued. */
    public List<String> unpublish(ResourceResolver resolver, String pagePath) throws ReplicationException {
        Session session = resolver.adaptTo(Session.class);
        List<String> done = new ArrayList<String>();
        // the manifest first: once it is gone nothing on Publish points at the data files any more
        String manifest = SnapshotStore.ROOT + "/" + SnapshotStore.MANIFEST;
        done.addAll(replicate(resolver, session, ReplicationActionType.DEACTIVATE, activated(resolver, session, one(manifest))));
        done.addAll(replicate(resolver, session, ReplicationActionType.DEACTIVATE, activated(resolver, session, one(pagePath))));
        Resource folder = resolver.getResource(SnapshotStore.ROOT);
        if (folder != null) {
            List<String> rest = new ArrayList<String>();
            for (Resource c : folder.getChildren()) {
                if (!c.getPath().equals(manifest)) { // already handled above
                    rest.add(c.getPath());
                }
            }
            done.addAll(replicate(resolver, session, ReplicationActionType.DEACTIVATE, activated(resolver, session, rest)));
        }
        return done;
    }

    /** Takes the given files off Publish where they are, before they are deleted. */
    public void retire(ResourceResolver resolver, List<String> paths) throws ReplicationException {
        Session session = resolver.adaptTo(Session.class);
        replicate(resolver, session, ReplicationActionType.DEACTIVATE, activated(resolver, session, paths));
    }

    private List<String> replicate(ResourceResolver resolver, Session session, ReplicationActionType type, List<String> paths)
            throws ReplicationException {
        for (int from = 0; from < paths.size(); from += BATCH) {
            List<String> chunk = paths.subList(from, Math.min(paths.size(), from + BATCH));
            replicator.replicate(session, type, chunk.toArray(new String[0]), null);
        }
        return paths;
    }

    private List<String> notActivated(ResourceResolver resolver, Session session, List<String> paths) {
        List<String> out = new ArrayList<String>();
        for (String p : paths) {
            if (resolver.getResource(p) != null && !isActivated(session, p)) {
                out.add(p);
            }
        }
        return out;
    }

    private List<String> activated(ResourceResolver resolver, Session session, List<String> paths) {
        List<String> out = new ArrayList<String>();
        for (String p : paths) {
            if (resolver.getResource(p) != null && isActivated(session, p)) {
                out.add(p);
            }
        }
        return out;
    }

    private boolean isActivated(Session session, String path) {
        ReplicationStatus status = replicator.getReplicationStatus(session, path);
        return status != null && status.isActivated();
    }

    private static List<String> one(String path) {
        List<String> l = new ArrayList<String>();
        l.add(path);
        return l;
    }
}
