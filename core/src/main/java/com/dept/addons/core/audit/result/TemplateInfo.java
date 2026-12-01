package com.dept.addons.core.audit.result;

import java.util.ArrayList;
import java.util.List;

/** One editable or static template. */
public final class TemplateInfo {

    public static final String EDITABLE = "editable";
    public static final String STATIC = "static";

    public String path = "";
    public String name = "";
    public String title = "";
    /** {@link #EDITABLE} or {@link #STATIC}. */
    public String kind = EDITABLE;
    /** {@code enabled}, {@code draft} or {@code disabled}; "" when the template says nothing; {@code n/a} for static. */
    public String status = "";
    public String templateType = "";
    public List<String> allowedPaths = new ArrayList<String>();
    public List<String> structureComponents = new ArrayList<String>();
    public List<String> initialComponents = new ArrayList<String>();
    public List<String> policies = new ArrayList<String>();
    public List<String> allowedComponents = new ArrayList<String>();
    public List<String> allowedGroups = new ArrayList<String>();
    public List<String> experienceFragments = new ArrayList<String>();
    /** Pages of the selected folders made from this template, sorted. */
    public List<String> usedByPages = new ArrayList<String>();
    public int livePages;
    public int notLivePages;
    /** Experience Fragment variations read that are made from this template; such a template is in use without a page. */
    public int fragmentVariations;
}
