package com.dept.addons.core.audit.component;

import java.util.ArrayList;
import java.util.List;

/** Two components that are the same, or nearly. */
public final class Duplicate {

    public String componentA = "";
    public String componentB = "";
    public String siteA = "";
    public String siteB = "";
    /** The share of files with the same content, 0 to 100; 100 only when no file differs. */
    public int similarity;
    public List<String> matchingFiles = new ArrayList<String>();
    public List<String> differingFiles = new ArrayList<String>();
    /** {@code remove-duplicate}, {@code merge} or {@code keep-separate}. */
    public String recommendation = "";
    /** {@code exact} or {@code near}. */
    public String kind = "";
    /** {@code same-site} or {@code cross-site}. */
    public String scope = "";
    /** Instances of each in the content the run read; 0 when it read none. */
    public int usageA;
    public int usageB;
    /** The resource type of the copy to keep: the more used one, and A when they are even or usage is not known. */
    public String canonical = "";
    /** What to do about the pair, in words. */
    public String remediation = "";
}
