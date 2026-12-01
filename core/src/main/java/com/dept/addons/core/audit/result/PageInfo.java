package com.dept.addons.core.audit.result;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** One page under a selected content folder. */
public final class PageInfo {

    public String path = "";
    public String title = "";
    /** The first folder below /content. */
    public String site = "";
    public String language = "";
    public String template = "";
    public String resourceType = "";
    /** A {@link PublishStatus} id. */
    public String status = PublishStatus.NOT_LIVE.getId();
    public String lastModified = "";
    /** True when the page is a live copy (Multi Site Manager). */
    public boolean liveCopy;
    /** Component nodes on the page, its {@code jcr:content} included. */
    public int componentCount;
    /** Resource type to number of nodes. */
    public Map<String, Integer> components = new TreeMap<String, Integer>();
    /** Experience Fragment folders the page includes. */
    public List<String> experienceFragments = new ArrayList<String>();
    public List<String> unresolvedComponents = new ArrayList<String>();
}
