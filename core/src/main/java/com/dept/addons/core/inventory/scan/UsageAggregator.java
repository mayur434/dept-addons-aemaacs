package com.dept.addons.core.inventory.scan;

import com.dept.addons.core.inventory.settings.WhereUsedMode;
import com.dept.addons.core.inventory.snapshot.PageRef;
import com.dept.addons.core.inventory.snapshot.ResourceTypes;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Turns the walk into "where used". Memory is bounded by (number of component types) x (page cap), never by the number
 * of pages. Each page counts once per component however many times the component sits on it. The caller walks each
 * page once (see {@link Roots#minimise}); no per-page set is kept, so memory does not grow with the size of the site.
 */
public final class UsageAggregator implements PageWalker.Visitor {

    private final WhereUsedMode mode;
    private final int pageCap;
    private final Map<String, Usage> byType = new HashMap<String, Usage>();
    private long pagesSeen;
    private long pagesCounted;

    public UsageAggregator(WhereUsedMode mode, int pageCap) {
        this.mode = mode;
        this.pageCap = pageCap;
    }

    @Override
    public void page(PageInfo page, Set<String> resourceTypes) {
        pagesSeen++;
        if (mode != WhereUsedMode.ALL && !page.published) {
            return;
        }
        pagesCounted++;
        PageRef ref = mode == WhereUsedMode.COUNTS_ONLY ? null : new PageRef(page.path, page.title);
        Set<String> keys = new HashSet<String>();
        for (String rt : resourceTypes) {
            keys.add(ResourceTypes.normalise(rt));
        }
        for (String k : keys) {
            Usage u = byType.get(k);
            if (u == null) {
                u = new Usage();
                byType.put(k, u);
            }
            u.add(ref, mode == WhereUsedMode.COUNTS_ONLY ? 0 : pageCap);
        }
    }

    /** Usage of a component, by normalised resource type; never null. */
    public Usage of(String resourceType) {
        Usage u = byType.get(ResourceTypes.normalise(resourceType));
        return u != null ? u : new Usage();
    }

    public long pagesSeen() {
        return pagesSeen;
    }

    public long pagesCounted() {
        return pagesCounted;
    }
}
