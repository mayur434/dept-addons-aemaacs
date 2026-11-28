package com.dept.addons.core.inventory.scan;

import com.day.cq.replication.ReplicationStatus;
import com.day.cq.replication.ReplicationStatusProvider;
import com.day.cq.wcm.api.Page;
import com.day.cq.wcm.api.PageManager;
import com.dept.addons.core.common.run.RunBudget;
import com.dept.addons.core.inventory.settings.WhereUsedMode;
import com.dept.addons.core.inventory.snapshot.PageRef;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.jcr.query.Query;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * "Where used": the pages that contain a component, found with one index-backed JCR-SQL2 query per component through the
 * Sling API ({@code ResourceResolver#findResources}) and mapped to pages with {@link PageManager}. This is the lookup the
 * shipped Oak index (a Lucene property index on {@code sling:resourceType}, scoped to {@code /content}) exists for; without
 * it the query would traverse the content tree, which Oak aborts after 100,000 nodes on Cloud Service.
 *
 * <p>A page counts once per component however many times the component is on it. In the default mode only pages that are
 * activated count, read for all the component's pages in one call with
 * {@link ReplicationStatusProvider#getBatchReplicationStatus} (page by page where the platform has no such service).
 */
public final class UsageCollector {

    private static final Logger LOG = LoggerFactory.getLogger(UsageCollector.class);

    static final int STATUS_BATCH = 500;

    private static final java.util.concurrent.atomic.AtomicBoolean WARNED = new java.util.concurrent.atomic.AtomicBoolean();

    /** How often a component is used and, up to a cap, where. {@code total} keeps counting past the cap. */
    public static final class Usage {
        public final int total;
        public final List<PageRef> pages;

        Usage(int total, List<PageRef> pages) {
            this.total = total;
            this.pages = pages;
        }
    }

    private UsageCollector() {
    }

    /** @param statusProvider optional; when null the status is read from each page */
    public static Usage lookup(ResourceResolver resolver, PageManager pages, ReplicationStatusProvider statusProvider,
            List<String> contentRoots, String resourceType, WhereUsedMode mode, int pageCap, RunBudget budget) {
        Iterator<Resource> hits = resolver.findResources(statement(contentRoots, resourceType), Query.JCR_SQL2);
        Map<String, Page> found = new LinkedHashMap<String, Page>();
        while (hits.hasNext()) {
            budget.checkpoint();
            Page page = pages.getContainingPage(hits.next());
            if (page != null && !found.containsKey(page.getPath())) {
                found.put(page.getPath(), page);
            }
        }
        Set<String> counted = mode == WhereUsedMode.ALL ? null : activated(resolver, statusProvider, found.values());
        int total = 0;
        List<PageRef> listed = new ArrayList<PageRef>();
        for (Page page : found.values()) {
            if (counted != null && !counted.contains(page.getPath())) {
                continue;
            }
            total++;
            if (mode != WhereUsedMode.COUNTS_ONLY && listed.size() < pageCap) {
                listed.add(new PageRef(page.getPath(), page.getTitle() == null ? page.getName() : page.getTitle()));
            }
        }
        return new Usage(total, listed);
    }

    /** The paths of the given pages that are activated. */
    private static Set<String> activated(ResourceResolver resolver, ReplicationStatusProvider provider, Collection<Page> pages) {
        Set<String> out = new HashSet<String>();
        if (provider == null) {
            for (Page page : pages) {
                ReplicationStatus status = page.adaptTo(ReplicationStatus.class);
                if (status != null && status.isActivated()) {
                    out.add(page.getPath());
                }
            }
            return out;
        }
        Map<String, Page> byPath = new LinkedHashMap<String, Page>();
        for (Page page : pages) {
            byPath.put(page.getPath(), page);
        }
        List<Resource> batch = new ArrayList<Resource>();
        for (Page page : pages) {
            Resource r = resolver.getResource(page.getPath());
            if (r != null) {
                batch.add(r);
            }
            if (batch.size() == STATUS_BATCH) {
                collect(provider, batch, byPath, out);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            collect(provider, batch, byPath, out);
        }
        return out;
    }

    /**
     * Reads the status of a batch of pages from the platform's provider. Found on AEM 6.5 LTS: the provider caches what it
     * returns, and a cached status still reads from the session of the run that asked first. That session is closed by the
     * time a later run reads it, which fails with "This session has been closed", so a second refresh failed while the first
     * worked. When the provider's answer cannot be read, the pages of the batch are asked one by one instead, which reads the
     * page itself with the current session and gives the same answer.
     */
    private static void collect(ReplicationStatusProvider provider, List<Resource> batch, Map<String, Page> byPath, Set<String> out) {
        Set<String> found = new HashSet<String>();
        try {
            Map<String, ReplicationStatus> statuses = provider.getBatchReplicationStatus(batch.toArray(new Resource[0]));
            for (Map.Entry<String, ReplicationStatus> e : statuses.entrySet()) {
                if (e.getValue() != null && e.getValue().isActivated()) {
                    found.add(e.getKey());
                }
            }
        } catch (RuntimeException unreadable) {
            // said once: a project has hundreds of components, and every one of them would repeat it on every refresh
            if (WARNED.compareAndSet(false, true)) {
                LOG.warn("The replication status provider gave a status that cannot be read ({}); the pages are read one by one "
                        + "instead (this is said once until the bundle restarts)", unreadable.toString());
            } else {
                LOG.debug("Reading {} page(s) one by one", batch.size());
            }
            found.clear();
            for (Resource r : batch) {
                Page page = byPath.get(r.getPath());
                ReplicationStatus status = page == null ? null : page.adaptTo(ReplicationStatus.class);
                if (status != null && status.isActivated()) {
                    found.add(r.getPath());
                }
            }
        }
        out.addAll(found);
    }

    /** The query for one resource type; the spelling with a leading /apps/ is included, as pages may use either. */
    static String statement(List<String> contentRoots, String resourceType) {
        StringBuilder roots = new StringBuilder();
        for (String root : contentRoots) {
            if (roots.length() > 0) {
                roots.append(" OR ");
            }
            roots.append("ISDESCENDANTNODE(s, '").append(quote(root)).append("')");
        }
        return "SELECT * FROM [nt:unstructured] AS s WHERE (" + roots + ") AND (s.[sling:resourceType] = '" + quote(resourceType)
                + "' OR s.[sling:resourceType] = '/apps/" + quote(resourceType) + "')";
    }

    private static String quote(String s) {
        return s.replace("'", "''");
    }
}
