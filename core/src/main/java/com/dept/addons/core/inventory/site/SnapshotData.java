package com.dept.addons.core.inventory.site;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A snapshot as the library pages read it back: the manifest, the catalog rows and the detail of every component. The shapes
 * mirror what {@code SnapshotBuilder} writes (a round-trip test keeps them in step); Gson fills the public fields from the JSON
 * and ignores what it does not know, so a minor schema change that only adds fields does not break reading.
 */
public final class SnapshotData {

    /** manifest.json */
    public static final class Manifest {
        public String schemaVersion = "";
        public String generatedAt = "";
        public Library library = new Library();
        public String settingsHash = "";
        public int componentCount;
        public List<ProjectState> projects = new ArrayList<ProjectState>();
        public Files files = new Files();
    }

    public static final class Library {
        public String title = "";
        public String description = "";
        public String whereUsed = "published";
    }

    public static final class ProjectState {
        public String name = "";
        public String state = "";
        public int components;
        public String message = "";
        public String assetRoot = "";
    }

    public static final class Files {
        public String catalog = "";
        public List<String> details = new ArrayList<String>();
        public Map<String, String> usage = new HashMap<String, String>();
    }

    /** One entry of the catalog file. */
    public static final class Row {
        public String key = "";
        public String project = "";
        public String name = "";
        public String resourceType = "";
        public String title = "";
        public String description = "";
        public String group = "";
        public String category = "";
        public String categoryKey = "";
        public String subCategory = "";
        public String superType = "";
        public String owner = "";
        public String status = "";
        public String qualityGrade = "";
        public boolean hasDialog;
        public boolean documented;
        public int qualityScore;
        public int usageCount;
        public long createdAt;
        public long updatedAt;
        public int shard;
    }

    /** catalog.json */
    public static final class Catalog {
        public List<Row> components = new ArrayList<Row>();
    }

    public static final class Field {
        public String name = "";
        public String label = "";
        public String type = "";
        public boolean required;
    }

    /** One entry of a detail shard. */
    public static final class Detail {
        public boolean container;
        public boolean dialogInherited;
        public boolean hasEditConfig;
        public boolean hasDesignDialog;
        public String version = "";
        public List<String> tags = new ArrayList<String>();
        public List<String> qualityMissing = new ArrayList<String>();
        public List<Field> dialog = new ArrayList<Field>();
    }

    public static final class PageUse {
        public String path = "";
        public String title = "";
    }

    /** One entry of a usage file. */
    public static final class Usage {
        public int total;
        public List<PageUse> pages = new ArrayList<PageUse>();
    }

    public final Manifest manifest;
    public final List<Row> rows;
    public final Map<String, Detail> details;

    SnapshotData(Manifest manifest, List<Row> rows, Map<String, Detail> details) {
        this.manifest = manifest;
        this.rows = Collections.unmodifiableList(rows);
        this.details = Collections.unmodifiableMap(details);
    }

    public Detail detailOf(Row row) {
        Detail d = details.get(row.key);
        return d != null ? d : new Detail();
    }

    public ProjectState project(String name) {
        for (ProjectState p : manifest.projects) {
            if (p.name.equals(name)) {
                return p;
            }
        }
        return null;
    }
}
