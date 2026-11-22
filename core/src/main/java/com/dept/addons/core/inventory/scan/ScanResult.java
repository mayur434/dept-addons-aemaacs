package com.dept.addons.core.inventory.scan;

import com.dept.addons.core.inventory.snapshot.ComponentEntry;
import java.util.Collections;
import java.util.List;

/** The components found under one project's component root, and why others were left out. */
public final class ScanResult {

    public final boolean rootFound;
    public final List<ComponentEntry> components;
    /** Components without a group or in an excluded group (hidden). */
    public final int hidden;
    /** Containers, parsys, pages and the like. */
    public final int structural;

    ScanResult(boolean rootFound, List<ComponentEntry> components, int hidden, int structural) {
        this.rootFound = rootFound;
        this.components = Collections.unmodifiableList(components);
        this.hidden = hidden;
        this.structural = structural;
    }
}
