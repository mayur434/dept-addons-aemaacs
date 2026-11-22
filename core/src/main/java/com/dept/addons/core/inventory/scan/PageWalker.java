package com.dept.addons.core.inventory.scan;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/**
 * Walks a page tree and reports, for each page, the distinct resource types used inside it.
 *
 * <p>Why a walk and not a query: Oak aborts a query that has to read more than 100,000 nodes, and there is no index on
 * {@code sling:resourceType} out of the box (measured in Phase 0 on the Cloud SDK and on 6.5 LTS). The walk has no such
 * limit and no index to wait for; it is the fallback when the usage index is not ready, and the reference the indexed
 * path is compared against.
 *
 * <p>Load: iterative (a deep tree cannot overflow the stack), lazy (children are never loaded as a whole level), read-only,
 * visits only pages and folders on the way down and only {@code jcr:content} subtrees for components, and calls
 * {@link RunBudget#checkpoint()} on every node so it can be cancelled, time-boxed and throttled.
 */
public final class PageWalker {

    static final String PAGE = "cq:Page";
    static final String CONTENT = "jcr:content";
    static final String RESOURCE_TYPE = "sling:resourceType";

    /** Receives each page. The set is reused between calls: copy what you keep. */
    public interface Visitor {
        void page(PageInfo page, Set<String> resourceTypes);
    }

    private PageWalker() {
    }

    /** Returns the number of pages visited. */
    public static long walk(RepoNode root, RunBudget budget, Visitor visitor) {
        long pages = 0;
        Deque<RepoNode> pending = new ArrayDeque<RepoNode>();
        pending.push(root);
        Set<String> types = new HashSet<String>();
        while (!pending.isEmpty()) {
            RepoNode node = pending.pop();
            budget.checkpoint();
            if (PAGE.equals(node.primaryType())) {
                RepoNode content = node.child(CONTENT);
                types.clear();
                if (content != null) {
                    collectResourceTypes(content, budget, types);
                }
                visitor.page(info(node, content), types);
                pages++;
            }
            for (RepoNode child : node.children()) {
                if (!CONTENT.equals(child.name()) && isTraversable(child.primaryType())) {
                    pending.push(child);
                }
            }
        }
        return pages;
    }

    private static boolean isTraversable(String primaryType) {
        return PAGE.equals(primaryType) || "sling:Folder".equals(primaryType) || "sling:OrderedFolder".equals(primaryType)
                || "nt:folder".equals(primaryType);
    }

    private static void collectResourceTypes(RepoNode content, RunBudget budget, Set<String> out) {
        Deque<RepoNode> stack = new ArrayDeque<RepoNode>();
        stack.push(content);
        while (!stack.isEmpty()) {
            RepoNode n = stack.pop();
            budget.checkpoint();
            String rt = n.string(RESOURCE_TYPE);
            if (rt != null && !rt.isEmpty()) {
                out.add(rt);
            }
            for (RepoNode c : n.children()) {
                stack.push(c);
            }
        }
    }

    private static PageInfo info(RepoNode page, RepoNode content) {
        if (content == null) {
            return new PageInfo(page.path(), page.name(), false);
        }
        String action = content.string("cq:lastReplicationAction_publish");
        if (action == null) {
            action = content.string("cq:lastReplicationAction");
        }
        String title = content.string("jcr:title");
        return new PageInfo(page.path(), title == null ? page.name() : title, "Activate".equals(action));
    }
}
