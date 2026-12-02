package com.dept.addons.core.audit.result;

import com.dept.addons.core.audit.component.ComponentAnalysis;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The technical result of a run, stored as {@link #FILE} by the analyse stage. A flag such as {@link #usageRead} says
 * whether something was looked at: an empty list with a false flag means "not looked for", never "none found". Paths are
 * repository paths; instants are ISO-8601 strings; an unknown text is "".
 */
public final class AuditResult {

    public static final String FILE = "analysis.json.gz";
    /** Raised when the stored shape changes in a way a reader must know about. */
    public static final int VERSION = 2;

    public int version = VERSION;
    public String runId = "";
    /** The focus id. */
    public String focus = "";
    public List<String> projects = new ArrayList<String>();
    public List<String> contentRoots = new ArrayList<String>();
    public List<String> experienceFragmentRoots = new ArrayList<String>();
    /** Folders that were not read. */
    public List<String> leaveOutFolders = new ArrayList<String>();
    /** Folders of generated pages of which a few pages were read, each with how many: "/path (5 of 3,000 pages read)". */
    public List<String> sampledFolders = new ArrayList<String>();
    /** The filters of the request; empty means everything. */
    public List<String> componentFilter = new ArrayList<String>();
    public List<String> componentGroupFilter = new ArrayList<String>();
    public List<String> templateFilter = new ArrayList<String>();
    /**
     * A page status filter id: {@code all}, {@code live} or {@code not-live}. The filter narrows {@link #pages} and every list
     * of page paths. Statuses, instance counts and live / not live counts always describe everything the run read, so whether
     * something is used is told by those and never by a page list.
     */
    public String pageStatus = "all";
    /** When content was last read from the repository; "" when the run reads no content. */
    public String contentReadAt = "";

    public boolean componentsRead;
    public boolean usageRead;
    public boolean templatesRead;
    public boolean fragmentsRead;

    /** Components, duplicates and shared names; null when components were not read. */
    public ComponentAnalysis components;
    /** Sorted by path. */
    public List<PageInfo> pages = new ArrayList<PageInfo>();
    /** One per component, and per OOTB resource type found in content; sorted by resource type. */
    public List<ComponentUsage> usage = new ArrayList<ComponentUsage>();
    /** Sorted by path. */
    public List<TemplateInfo> templates = new ArrayList<TemplateInfo>();
    /** Most used first. */
    public List<UnresolvedTemplate> unresolvedTemplates = new ArrayList<UnresolvedTemplate>();
    /** Sorted by path. */
    public List<FragmentInfo> fragments = new ArrayList<FragmentInfo>();
    /** Most used first, then by resource type. */
    public List<UnresolvedType> unresolvedTypes = new ArrayList<UnresolvedType>();
    /** Plain sentences about anything that limits the result. */
    public List<String> warnings = new ArrayList<String>();
    public ReadVolume volume = new ReadVolume();
    /** The headline counts, shown on the run. */
    public Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
}
