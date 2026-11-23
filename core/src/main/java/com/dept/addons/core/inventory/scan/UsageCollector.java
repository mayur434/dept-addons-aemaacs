package com.dept.addons.core.inventory.scan;

import com.day.cq.replication.ReplicationStatus;
import com.day.cq.replication.ReplicationStatusProvider;
import com.day.cq.wcm.api.Page;
import com.day.cq.wcm.api.PageManager;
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

    static final int STATUS_BATCH = 500;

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
        List<Resource> batch = new ArrayList<Resource>();
        for (Page page : pages) {
            Resource r = resolver.getResource(page.getPath());
            if (r != null) {
                batch.add(r);
            }
            if (batch.size() == STATUS_BATCH) {
                collect(provider, batch, out);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            collect(provider, batch, out);
        }
        return out;
    }

    private static void collect(ReplicationStatusProvider provider, List<Resource> batch, Set<String> out) {
        Map<String, ReplicationStatus> statuses = provider.getBatchReplicationStatus(batch.toArray(new Resource[0]));
        for (Map.Entry<String, ReplicationStatus> e : statuses.entrySet()) {
            if (e.getValue() != null && e.getValue().isActivated()) {
                out.add(e.getKey());
            }
        }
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
