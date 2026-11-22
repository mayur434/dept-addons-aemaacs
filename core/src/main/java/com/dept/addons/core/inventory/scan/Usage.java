package com.dept.addons.core.inventory.scan;

import com.dept.addons.core.inventory.snapshot.PageRef;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** How often one component is used and, up to a cap, where. {@code total} keeps counting past the cap. */
public final class Usage {

    private int total;
    private final List<PageRef> pages = new ArrayList<PageRef>();

    void add(PageRef page, int cap) {
        total++;
        if (page != null && pages.size() < cap) {
            pages.add(page);
        }
    }

    public int total() {
        return total;
    }

    public List<PageRef> pages() {
        return Collections.unmodifiableList(pages);
    }
}
