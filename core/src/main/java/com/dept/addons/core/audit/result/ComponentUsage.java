package com.dept.addons.core.audit.result;

import java.util.ArrayList;
import java.util.List;

/** Where one resource type is used. */
public final class ComponentUsage {

    public static final String USED = "used";
    /** Only through components that inherit from it. */
    public static final String INDIRECT = "indirect";
    public static final String UNUSED = "unused";

    public String resourceType = "";
    /** Nodes on pages, in Experience Fragment variants and in template structure and initial content. */
    public int instances;
    /** Nodes of components that inherit from this one. */
    public int indirectInstances;
    /** Pages with at least one node, sorted. */
    public List<String> pages = new ArrayList<String>();
    public int livePages;
    public int notLivePages;
    public List<String> templates = new ArrayList<String>();
    public List<String> experienceFragments = new ArrayList<String>();
    /** {@link #USED}, {@link #INDIRECT} or {@link #UNUSED}. */
    public String status = UNUSED;
    /** Allowed by name or group in at least one template policy. */
    public boolean policyAllowed;
}
