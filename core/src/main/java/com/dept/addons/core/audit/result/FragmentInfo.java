package com.dept.addons.core.audit.result;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** One Experience Fragment with its variations. */
public final class FragmentInfo {

    /** The folder that holds the variations. */
    public String path = "";
    public String title = "";
    public String site = "";
    /** Variation page path to its {@link PublishStatus} id. */
    public Map<String, String> variants = new TreeMap<String, String>();
    /** Resource types in any variation, sorted. */
    public List<String> components = new ArrayList<String>();
    public List<String> usedOnPages = new ArrayList<String>();
    public int usedOnLivePages;
    /** With {@link #usedOnLivePages}, counts every page that includes the fragment, whatever the page status filter shows. */
    public int usedOnNotLivePages;
    public List<String> usedInTemplates = new ArrayList<String>();
    public List<String> usedInFragments = new ArrayList<String>();
    public String lastModified = "";
}
