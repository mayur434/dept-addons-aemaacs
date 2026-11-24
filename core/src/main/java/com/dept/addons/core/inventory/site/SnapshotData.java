package com.dept.addons.core.inventory.site;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The library as the pages read it back from {@code library.json}. The shapes mirror what {@code SnapshotBuilder} writes (a
 * round-trip test keeps them in step); Gson fills the public fields from the JSON and ignores what it does not know, so a minor
 * schema change that only adds fields does not break reading.
 */
public final class SnapshotData {

    /** library.json: the library's own settings, the state of each project and every component. */
    public static final class Document {
        public String schemaVersion = "";
        public String generatedAt = "";
        public Library library = new Library();
        public String settingsHash = "";
        public int componentCount;
        public List<ProjectState> projects = new ArrayList<ProjectState>();
        public List<Component> components = new ArrayList<Component>();
    }

    public static final class Library {
        public String title = "";
        public String description = "";
        public String whereUsed = "published";
        /** The sections the detail page carries (business, authors, tech); a library written without the option carries all. */
        public List<String> detailSections = new ArrayList<String>(Arrays.asList("business", "authors", "tech"));
    }

    public static final class ProjectState {
        public String name = "";
        public String state = "";
        public int components;
        public String message = "";
        public String assetRoot = "";
    }

    public static final class Field {
        public String name = "";
        public String label = "";
        public String type = "";
        public boolean required;
    }

    /** One component, with everything the listing and its detail page need. */
    public static final class Component {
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

    public final Document document;
    public final List<Component> components;

    SnapshotData(Document document) {
        this.document = document;
        this.components = Collections.unmodifiableList(document.components == null ? new ArrayList<Component>() : document.components);
    }

    public Library library() {
        return document.library;
    }

    public ProjectState project(String name) {
        for (ProjectState p : document.projects) {
            if (p.name.equals(name)) {
                return p;
            }
        }
        return null;
    }
}
