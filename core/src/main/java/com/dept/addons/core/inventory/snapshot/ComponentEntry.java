package com.dept.addons.core.inventory.snapshot;

import java.util.Collections;
import java.util.List;

/**
 * A component as the library shows it. The fields are the complete list of what can reach Publish: there is no field for
 * a source path, a user or a dialog default, so they cannot leak by accident.
 */
public final class ComponentEntry {

    public final String project;
    /** Resource type without a leading /apps/ or /libs/ (the builder normalises it). */
    public final String resourceType;
    public final String title;
    public final String description;
    public final String group;
    public final String category;
    public final Classification classification;
    public final String superType;
    public final boolean deprecated;
    /** A DAM path under /content/dam, or null. */
    public final String thumbnail;
    public final List<DialogField> dialog;
    /** Pages that use the component, as selected by the where-used mode; the total may exceed the pages listed. */
    public final int usageCount;
    public final List<PageRef> pages;

    public ComponentEntry(String project, String resourceType, String title, String description, String group, String category,
            Classification classification, String superType, boolean deprecated, String thumbnail, List<DialogField> dialog,
            int usageCount, List<PageRef> pages) {
        this.project = project;
        this.resourceType = resourceType;
        this.title = title;
        this.description = description;
        this.group = group;
        this.category = category;
        this.classification = classification;
        this.superType = superType;
        this.deprecated = deprecated;
        this.thumbnail = thumbnail;
        this.dialog = Collections.unmodifiableList(dialog);
        this.usageCount = usageCount;
        this.pages = Collections.unmodifiableList(pages);
    }
}
