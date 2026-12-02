package com.dept.addons.core.audit.content;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The records the content stages store for the analyse stage, as JSON. Only the fields listed here are ever kept of what a
 * run reads: no user id, name or address of a person is among them (scope document, section 16.1).
 */
public final class ContentData {

    private ContentData() {
    }

    /** Nodes of one resource type below one page. A page can appear in several records for the same type. */
    public static final class Hit {
        /** The page: the path before {@code /jcr:content}. */
        public String page = "";
        /** The resource type, normalised. */
        public String type = "";
        public int count;

        public Hit() {
        }

        public Hit(String page, String type, int count) {
            this.page = page;
            this.type = type;
            this.count = count;
        }
    }

    /** What was read of one page, from its {@code jcr:content} node. */
    public static final class Page {
        public String path = "";
        public String title = "";
        public String template = "";
        public String resourceType = "";
        /** A publish status id. */
        public String status = "";
        public String lastModified = "";
        public String language = "";
        public boolean liveCopy;
        /** True for a page below one of the Experience Fragment folders of the request. */
        public boolean fragment;
        /** True for an Experience Fragment variation. */
        public boolean variant;
        /** Experience Fragment paths named by a property of {@code jcr:content}. */
        public List<String> references = new ArrayList<String>();
    }

    /** One component node that includes an Experience Fragment. */
    public static final class Reference {
        public String page = "";
        public String target = "";

        public Reference() {
        }

        public Reference(String page, String target) {
            this.page = page;
            this.target = target;
        }
    }

    /** One template that was found. */
    public static final class Template {
        public String path = "";
        public String name = "";
        public String title = "";
        public String kind = "";
        public String status = "";
        public String templateType = "";
        public List<String> allowedPaths = new ArrayList<String>();
        /** Resource type to number of nodes below {@code structure}. */
        public Map<String, Integer> structure = new TreeMap<String, Integer>();
        /** Resource type to number of nodes below {@code initial}. */
        public Map<String, Integer> initial = new TreeMap<String, Integer>();
        public Set<String> policies = new LinkedHashSet<String>();
        public Set<String> allowedComponents = new LinkedHashSet<String>();
        public Set<String> allowedGroups = new LinkedHashSet<String>();
        public Set<String> references = new LinkedHashSet<String>();
    }

    /** The templates of a run, and what any policy of their configurations allows. */
    public static final class Templates {
        public List<Template> templates = new ArrayList<Template>();
        public Set<String> policyComponents = new LinkedHashSet<String>();
        public Set<String> policyGroups = new LinkedHashSet<String>();
    }

    /** The pages that stand for a folder of generated pages. */
    public static final class Sample {
        /** How many pages the folder holds. */
        public int pages;
        /** The pages that were read, in the order of their paths. */
        public List<String> read = new ArrayList<String>();
        /** Where to search for the content of each of them. */
        public List<String> folders = new ArrayList<String>();
    }

    /** Where the content stages are: saved together with the stage file parts it names, so a repeated stage goes on from here. */
    public static final class State {
        public String contentReadAt = "";
        public long indexHits;
        /** The part of {@code indexHits} that listing the pages added, taken off again when a repeated stage lists them anew. */
        public long listingHits;
        /** (Page, component type) pairs saved in the usage records, and the places saved that include a fragment. */
        public long pagePairs;
        public int pagesRead;
        public int pauses;
        public long millisPaused;
        /** Kind of stage file to the number of its parts. */
        public Map<String, Integer> parts = new LinkedHashMap<String, Integer>();
        /** Parts of queries that are finished, and those that had to be split into sub-folders. */
        public Set<String> done = new LinkedHashSet<String>();
        public Set<String> split = new LinkedHashSet<String>();
        /** Folder to its resource types as written in content, each with its number of nodes. */
        public Map<String, Map<String, Long>> types = new LinkedHashMap<String, Map<String, Long>>();
        /** Normalised resource types whose nodes were asked for. */
        public Set<String> queriedTypes = new LinkedHashSet<String>();
        /** Types found in content that are defined under /libs. */
        public Set<String> platformTypes = new LinkedHashSet<String>();
        /** Types found in content that are defined under /apps, outside the selected projects' components. */
        public Set<String> otherAppTypes = new LinkedHashSet<String>();
        /** The configuration folders ({@code cq:conf}) named by the content that was read. */
        public Set<String> configurations = new LinkedHashSet<String>();
        /** The last page that was read; pages are read in the order of their paths. */
        public String lastPage = "";
        public boolean pagesDone;
        public boolean templatesDone;
        public Set<String> warnings = new LinkedHashSet<String>();
        /** Each folder read as a sample to its pages. */
        public Map<String, Sample> samples = new LinkedHashMap<String, Sample>();
        /** Whether it was decided yet to read from an earlier run (decided once, so a repeated stage goes the same way). */
        public boolean baseDecided;
        /** The earlier run whose data this run reads from, for the pages that did not change; "" when it reads everything. */
        public String baseRun = "";
        /** When the data last was read in full, which is when the earlier run's data was; "" for a run that reads everything. */
        public String fullReadAt = "";
        /** Pages read again because they changed, and pages taken over from the earlier run. */
        public int pagesReread;
        public int pagesCarried;
        /** Folder and resource type where the index and the earlier data did not agree: those were asked for in full. */
        public Set<String> askedAgain = new LinkedHashSet<String>();
    }
}
