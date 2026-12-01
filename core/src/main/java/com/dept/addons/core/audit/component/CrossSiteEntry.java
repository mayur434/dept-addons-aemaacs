package com.dept.addons.core.audit.component;

import java.util.ArrayList;
import java.util.List;

/** One component name that exists in several projects, and how far the copies differ. */
public final class CrossSiteEntry {

    public String leafName = "";
    public List<String> sites = new ArrayList<String>();
    public boolean identical;
    public int similarity;
    public List<String> differences = new ArrayList<String>();
}
