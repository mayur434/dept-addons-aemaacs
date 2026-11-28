package com.dept.addons.core.inventory.refresh;

import com.day.cq.replication.ReplicationActionType;
import com.day.cq.replication.ReplicationException;
import com.day.cq.replication.ReplicationStatus;
import com.day.cq.replication.Replicator;
import com.dept.addons.core.inventory.template.TemplateUpdater;
import java.util.ArrayList;
import java.util.List;
import javax.jcr.Session;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * Publishes and unpublishes the library through the replication API ({@link Replicator}). The files have fixed names and are
 * overwritten by every run, so publishing activates, in this order, all usage files (bulk calls of at most {@value #BATCH} paths,
 * the size Adobe recommends for a transactional guarantee), the library page when it is not yet there (later page edits are the
 * authors' to publish), and last {@code library.json}. Publish therefore keeps rendering the previous library until the new one
 * arrives, and the new library replaces it as one file. Unpublishing deactivates whatever is activated, the library first. What is
 * activated is read with {@link Replicator#getReplicationStatus}, so repeating an unpublish changes nothing.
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
    public List<String> publish(ResourceResolver resolver, String pagePath) throws ReplicationException {
        Session session = resolver.adaptTo(Session.class);
        List<String> done = new ArrayList<String>();
        // the files are overwritten by every run, so they are all sent again, whatever their status
        done.addAll(replicate(resolver, session, ReplicationActionType.ACTIVATE, SnapshotStore.usagePaths(resolver)));
        done.addAll(replicate(resolver, session, ReplicationActionType.ACTIVATE, notActivated(resolver, session, one(pagePath))));
        // the library is always last: Publish switches to the new library only when everything it reads is there
        String library = SnapshotStore.ROOT + "/" + SnapshotStore.LIBRARY;
        replicator.replicate(session, ReplicationActionType.ACTIVATE, library);
        done.add(library);
        return done;
    }

    /**
     * After the page template was updated: sends the template and its policies, then the library page (it has the areas the new
     * template has, and Publish renders the page from the template it has). The page goes with whatever authors changed on it, so
     * this is for the explicit update only. Returns the paths queued.
     */
    public List<String> publishTemplate(ResourceResolver resolver, String pagePath) throws ReplicationException {
        Session session = resolver.adaptTo(Session.class);
        List<String> done = new ArrayList<String>();
        done.addAll(replicate(resolver, session, ReplicationActionType.ACTIVATE, TemplateUpdater.publishPaths(resolver)));
        if (resolver.getResource(pagePath) != null) {
            replicator.replicate(session, ReplicationActionType.ACTIVATE, pagePath);
            done.add(pagePath);
        }
        return done;
    }

    /** Takes everything of the library off Publish; returns the paths queued. */
    public List<String> unpublish(ResourceResolver resolver, String pagePath) throws ReplicationException {
        Session session = resolver.adaptTo(Session.class);
        List<String> done = new ArrayList<String>();
        // the library first: once it is gone nothing on Publish reads the usage files any more
        String library = SnapshotStore.ROOT + "/" + SnapshotStore.LIBRARY;
        done.addAll(replicate(resolver, session, ReplicationActionType.DEACTIVATE, activated(resolver, session, one(library))));
        done.addAll(replicate(resolver, session, ReplicationActionType.DEACTIVATE, activated(resolver, session, one(pagePath))));
        Resource folder = resolver.getResource(SnapshotStore.ROOT);
        if (folder != null) {
            List<String> rest = new ArrayList<String>();
            for (Resource c : folder.getChildren()) {
                if (!c.getPath().equals(library)) { // already handled above
                    rest.add(c.getPath());
                }
            }
            done.addAll(replicate(resolver, session, ReplicationActionType.DEACTIVATE, activated(resolver, session, rest)));
        }
        return done;
    }

    /** Takes the given files off Publish where they are, before they are deleted (usage files of projects that left the library). */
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
