package com.dept.addons.core.audit.result;

import java.util.ArrayList;
import java.util.List;

/** A template that pages name but that was not found. */
public final class UnresolvedTemplate {

    public String path = "";
    public int pageCount;
    public List<String> pages = new ArrayList<String>();
}
