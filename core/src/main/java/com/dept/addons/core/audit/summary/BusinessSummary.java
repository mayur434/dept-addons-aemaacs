package com.dept.addons.core.audit.summary;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The business result of a run, stored as {@link #FILE} by the report stage and shown by the console. It holds no paths and
 * no resource types: only it may leave AEM by email. A metric whose data the run did not read is left out.
 */
public final class BusinessSummary {

    public static final String FILE = "summary.json.gz";
    public static final int VERSION = 1;

    public static final String GREEN = "green";
    public static final String AMBER = "amber";
    public static final String RED = "red";
    /** For a metric without benchmarks. */
    public static final String NONE = "none";

    public int version = VERSION;
    public String runId = "";
    public String focus = "";
    public List<String> projects = new ArrayList<String>();
    /** "" when the run read no content. */
    public String contentReadAt = "";
    /** 0 to 100; null when no metric has a benchmark. */
    public Integer overallScore;
    /** The colour of the overall score: {@link #GREEN}, {@link #AMBER}, {@link #RED} or {@link #NONE}. */
    public String overallStatus = NONE;
    /** Duplicate pairs and the components they involve; null when files were not compared. */
    public Duplication duplication;
    public List<AreaScore> areas = new ArrayList<AreaScore>();
    public List<Value> metrics = new ArrayList<Value>();
    /** Metric ids that are columns of {@link #sites}. */
    public List<String> siteMetrics = new ArrayList<String>();
    /** Metric id to the heading of its site column: for one site a metric counts what that site's pages use. */
    public Map<String, String> siteLabels = new LinkedHashMap<String, String>();
    public List<SiteRow> sites = new ArrayList<SiteRow>();
    /** Component titles, most used first, at most ten. */
    public List<TopComponent> topComponents = new ArrayList<TopComponent>();
    /** Components of one project used on the sites of a project (or of the same one). */
    public List<ProjectUse> projectUse = new ArrayList<ProjectUse>();
    /** The run the trend compares with; "" when there is none. */
    public String previousRunId = "";
    public String previousContentReadAt = "";
    public List<String> notes = new ArrayList<String>();

    public static final class AreaScore {
        public String id = "";
        public String label = "";
        /** 0 to 100; null when no metric of the area has a benchmark. */
        public Integer score;
        /** The colour of the score. */
        public String status = NONE;
    }

    public static final class Value {
        /** A {@link Metric} id. */
        public String id = "";
        public String area = "";
        public String label = "";
        /** A {@link Metric.Unit} id. */
        public String unit = "";
        public double value;
        /** For a share: how many, and out of how many. Null otherwise. */
        public Integer count;
        public Integer total;
        /** For a metric that counts components with a copy: how many pairs of copies they make. Null otherwise. */
        public Integer pairs;
        /** {@link #GREEN}, {@link #AMBER}, {@link #RED} or {@link #NONE}. */
        public String status = NONE;
        /** In words, such as "amber above 10%, red above 25%"; "" when there is none. */
        public String benchmark = "";
        public Double previousValue;
        /** {@code better}, {@code worse}, {@code same}, {@code up}, {@code down}, or "" without a previous value. */
        public String trend = "";
        public String impact = "";
        public String action = "";
        public String effort = "";
    }

    /**
     * Pairs of components by how alike their files are: identical, near-identical ({@link Rules#NEAR_SIMILARITY}% or
     * more) and similar (less). A component can be in pairs of more than one kind.
     */
    public static final class Duplication {
        public int identicalPairs;
        public int identicalComponents;
        public int nearPairs;
        public int nearComponents;
        public int similarPairs;
        public int similarComponents;
    }

    public static final class SiteRow {
        public String site = "";
        /** Pages of the site that the run read; 0 for a site known only from its Experience Fragments. */
        public int pages;
        public int livePages;
        /** Metric id to value; a metric the site has no value for is left out. */
        public Map<String, Double> values = new LinkedHashMap<String, Double>();
    }

    public static final class TopComponent {
        public String title = "";
        public String project = "";
        public int pages;
        public int livePages;
    }

    public static final class ProjectUse {
        public String ownerProject = "";
        public String usingSite = "";
        public int components;
        public int livePages;
        public int notLivePages;
    }
}
