package com.dept.addons.core.inventory.scan;

import com.day.cq.replication.ReplicationStatus;
import com.day.cq.wcm.api.Page;
import com.day.cq.wcm.api.PageManager;
import com.dept.addons.core.inventory.settings.WhereUsedMode;
import com.dept.addons.core.inventory.snapshot.PageRef;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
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
 * activated ({@link ReplicationStatus}) count.
 */
public final class UsageCollector {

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

    public static Usage lookup(ResourceResolver resolver, PageManager pages, List<String> contentRoots, String resourceType,
            WhereUsedMode mode, int pageCap, RunBudget budget) {
        Iterator<Resource> hits = resolver.findResources(statement(contentRoots, resourceType), Query.JCR_SQL2);
        Set<String> seen = new LinkedHashSet<String>();
        List<PageRef> listed = new ArrayList<PageRef>();
        while (hits.hasNext()) {
            budget.checkpoint();
            Page page = pages.getContainingPage(hits.next());
            if (page == null || !seen.add(page.getPath())) {
                continue;
            }
            if (mode != WhereUsedMode.ALL && !isActivated(page)) {
                seen.remove(page.getPath());
                continue;
            }
            if (mode != WhereUsedMode.COUNTS_ONLY && listed.size() < pageCap) {
                listed.add(new PageRef(page.getPath(), page.getTitle() == null ? page.getName() : page.getTitle()));
            }
        }
        return new Usage(seen.size(), listed);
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

    private static boolean isActivated(Page page) {
        ReplicationStatus status = page.adaptTo(ReplicationStatus.class);
        return status != null && status.isActivated();
    }
}
