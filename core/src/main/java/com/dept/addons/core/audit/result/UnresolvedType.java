package com.dept.addons.core.audit.result;

import java.util.ArrayList;
import java.util.List;

/** A resource type used in content that no selected project or AEM defines, or a deprecated one. */
public final class UnresolvedType {

    public static final String UNRESOLVED = "unresolved";
    public static final String LEGACY = "legacy";

    public String resourceType = "";
    /** {@link #UNRESOLVED} or {@link #LEGACY}. */
    public String kind = UNRESOLVED;
    /** Nodes on pages and in Experience Fragment variations. */
    public int count;
    public int pageCount;
    /** Pages and Experience Fragment folders, sorted. */
    public List<String> pages = new ArrayList<String>();
}
