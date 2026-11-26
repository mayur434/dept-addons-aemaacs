package com.dept.addons.core.inventory.snapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A component as the library shows it: the fields of the extension's catalog entry that the micro-site uses. This is the
 * complete list of what can reach Publish. There is no field for a source path, a user, a dialog default value or an
 * image or README path (those are resolved live when a page is rendered), so none of them can leak by accident.
 * {@code documented} says a README existed when the run happened; it only feeds the quality score and the "Documented"
 * metric, the README section itself is decided live.
 */
public final class ComponentEntry {

    public final String project;
    /** Folder path relative to the component root, e.g. {@code content/hero}. Key of the detail URL and of the DAM folder. */
    public final String name;
    /** Without a leading /apps/ or /libs/ (the builder normalises it); how pages refer to the component. */
    public final String resourceType;
    public final String title;
    public final String description;
    public final String group;
    public final String category;
    public final String categoryKey;
    public final String subCategory;
    public final String superType;
    public final boolean container;
    public final boolean hasDialog;
    public final boolean dialogInherited;
    public final boolean hasEditConfig;
    public final boolean hasDesignDialog;
    public final List<DialogField> dialog;
    public final String owner;
    /** Lifecycle status: draft, active or deprecated (empty when the component does not say). */
    public final String status;
    public final String version;
    public final List<String> tags;
    public final long createdAt;
    public final long updatedAt;
    public final boolean documented;
    public final int qualityScore;
    public final String qualityGrade;
    public final List<String> qualityMissing;
    /** Pages that use the component, as selected by the where-used mode; the total may exceed the pages listed. */
    public final int usageCount;
    public final List<PageRef> pages;
    /** What the component's own definition says: the chain it is built on, editor behaviour, parts, properties, design dialog. */
    public final ComponentTech tech;

    private ComponentEntry(Builder b) {
        this.project = b.project;
        this.name = b.name;
        this.resourceType = b.resourceType;
        this.title = b.title;
        this.description = b.description;
        this.group = b.group;
        this.category = b.category;
        this.categoryKey = b.categoryKey;
        this.subCategory = b.subCategory;
        this.superType = b.superType;
        this.container = b.container;
        this.hasDialog = b.hasDialog;
        this.dialogInherited = b.dialogInherited;
        this.hasEditConfig = b.hasEditConfig;
        this.hasDesignDialog = b.hasDesignDialog;
        this.dialog = Collections.unmodifiableList(new ArrayList<DialogField>(b.dialog));
        this.owner = b.owner;
        this.status = b.status;
        this.version = b.version;
        this.tags = Collections.unmodifiableList(new ArrayList<String>(b.tags));
        this.createdAt = b.createdAt;
        this.updatedAt = b.updatedAt;
        this.documented = b.documented;
        this.qualityScore = b.qualityScore;
        this.qualityGrade = b.qualityGrade;
        this.qualityMissing = Collections.unmodifiableList(new ArrayList<String>(b.qualityMissing));
        this.usageCount = b.usageCount;
        this.pages = Collections.unmodifiableList(new ArrayList<PageRef>(b.pages));
        this.tech = b.tech;
    }

    public Builder toBuilder() {
        Builder b = new Builder(project, name, resourceType);
        b.title = title;
        b.description = description;
        b.group = group;
        b.category = category;
        b.categoryKey = categoryKey;
        b.subCategory = subCategory;
        b.superType = superType;
        b.container = container;
        b.hasDialog = hasDialog;
        b.dialogInherited = dialogInherited;
        b.hasEditConfig = hasEditConfig;
        b.hasDesignDialog = hasDesignDialog;
        b.dialog = dialog;
        b.owner = owner;
        b.status = status;
        b.version = version;
        b.tags = tags;
        b.createdAt = createdAt;
        b.updatedAt = updatedAt;
        b.documented = documented;
        b.qualityScore = qualityScore;
        b.qualityGrade = qualityGrade;
        b.qualityMissing = qualityMissing;
        b.usageCount = usageCount;
        b.pages = pages;
        b.tech = tech;
        return b;
    }

    public static Builder builder(String project, String name, String resourceType) {
        return new Builder(project, name, resourceType);
    }

    /** Fluent builder; every text defaults to the empty string and every list to empty. */
    public static final class Builder {
        private final String project;
        private final String name;
        private final String resourceType;
        private String title = "";
        private String description = "";
        private String group = "";
        private String category = "";
        private String categoryKey = "";
        private String subCategory = "";
        private String superType = "";
        private boolean container;
        private boolean hasDialog;
        private boolean dialogInherited;
        private boolean hasEditConfig;
        private boolean hasDesignDialog;
        private List<DialogField> dialog = new ArrayList<DialogField>();
        private String owner = "";
        private String status = "";
        private String version = "";
        private List<String> tags = new ArrayList<String>();
        private long createdAt;
        private long updatedAt;
        private boolean documented;
        private int qualityScore;
        private String qualityGrade = "F";
        private List<String> qualityMissing = new ArrayList<String>();
        private int usageCount;
        private List<PageRef> pages = new ArrayList<PageRef>();
        private ComponentTech tech = ComponentTech.NONE;

        private Builder(String project, String name, String resourceType) {
            this.project = project;
            this.name = name;
            this.resourceType = resourceType;
        }

        public Builder title(String v) { this.title = v; return this; }
        public Builder description(String v) { this.description = v; return this; }
        public Builder group(String v) { this.group = v; return this; }
        public Builder category(String key, String label) { this.categoryKey = key; this.category = label; return this; }
        public Builder subCategory(String v) { this.subCategory = v; return this; }
        public Builder superType(String v) { this.superType = v; return this; }
        public Builder container(boolean v) { this.container = v; return this; }
        public Builder dialog(boolean has, boolean inherited, boolean editConfig, boolean designDialog, List<DialogField> fields) {
            this.hasDialog = has;
            this.dialogInherited = inherited;
            this.hasEditConfig = editConfig;
            this.hasDesignDialog = designDialog;
            this.dialog = fields;
            return this;
        }
        public Builder governance(String owner, String status, String version, List<String> tags) {
            this.owner = owner;
            this.status = status;
            this.version = version;
            this.tags = tags;
            return this;
        }
        public Builder dates(long created, long updated) { this.createdAt = created; this.updatedAt = updated; return this; }
        public Builder quality(boolean documented, int score, String grade, List<String> missing) {
            this.documented = documented;
            this.qualityScore = score;
            this.qualityGrade = grade;
            this.qualityMissing = missing;
            return this;
        }
        public Builder usage(int total, List<PageRef> pages) { this.usageCount = total; this.pages = pages; return this; }

        public Builder tech(ComponentTech v) { this.tech = v == null ? ComponentTech.NONE : v; return this; }

        public ComponentEntry build() {
            return new ComponentEntry(this);
        }
    }
}
