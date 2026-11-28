package com.dept.addons.core.inventory.settings;

import com.dept.addons.core.common.validation.PathPolicy;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** The Setup console's settings as one immutable value. {@code version} is the optimistic-lock counter. */
public final class InventorySettings {

    public static final String DEFAULT_PAGE_PARENT = PathPolicy.OWN_CONTENT;
    public static final String DEFAULT_PAGE_NAME = "component-library";
    public static final int DEFAULT_PAGE_CAP = 500;
    public static final int DEFAULT_MAX_RUN_MINUTES = 60;
    public static final int MAX_PROJECTS = 200;

    public final long version;
    public final String title;
    public final String description;
    public final String pageParentPath;
    public final String pageName;
    public final List<ProjectSettings> projects;
    public final ScheduleSettings schedule;
    public final boolean publishEnabled;
    /** Groups to leave out in addition to {@code .hidden}, which is always left out. */
    public final List<String> excludedGroups;
    public final WhereUsedMode whereUsed;
    /** Most pages listed per component. */
    public final int pageCap;
    public final int maxRunMinutes;
    /** Leave out the helper components (container, grid, parsys, page): they are not for the business. On unless switched off. */
    public final boolean hideHelpers;
    /** Components to leave out, by folder name ({@code section}) or by path under the component folder ({@code content/spacer}). */
    public final List<String> hiddenComponents;
    /** Components to leave out because their {@code sling:resourceSuperType} contains one of these texts. */
    public final List<String> hiddenSuperTypes;
    /** The sections the component detail page carries. */
    public final Set<DetailSection> detailSections;

    public InventorySettings(long version, String title, String description, String pageParentPath, String pageName,
            List<ProjectSettings> projects, ScheduleSettings schedule, boolean publishEnabled, List<String> excludedGroups,
            WhereUsedMode whereUsed, int pageCap, int maxRunMinutes) {
        this(version, title, description, pageParentPath, pageName, projects, schedule, publishEnabled, excludedGroups, whereUsed, pageCap,
                maxRunMinutes, true, Collections.<String>emptyList(), Collections.<String>emptyList(), EnumSet.allOf(DetailSection.class));
    }

    public InventorySettings(long version, String title, String description, String pageParentPath, String pageName,
            List<ProjectSettings> projects, ScheduleSettings schedule, boolean publishEnabled, List<String> excludedGroups,
            WhereUsedMode whereUsed, int pageCap, int maxRunMinutes, boolean hideHelpers, List<String> hiddenComponents,
            List<String> hiddenSuperTypes, Set<DetailSection> detailSections) {
        this.hideHelpers = hideHelpers;
        this.hiddenComponents = Collections.unmodifiableList(hiddenComponents);
        this.hiddenSuperTypes = Collections.unmodifiableList(hiddenSuperTypes);
        this.detailSections = Collections.unmodifiableSet(detailSections.isEmpty() ? EnumSet.noneOf(DetailSection.class) : EnumSet.copyOf(detailSections));
        this.version = version;
        this.title = title;
        this.description = description;
        this.pageParentPath = pageParentPath;
        this.pageName = pageName;
        this.projects = Collections.unmodifiableList(projects);
        this.schedule = schedule;
        this.publishEnabled = publishEnabled;
        this.excludedGroups = Collections.unmodifiableList(excludedGroups);
        this.whereUsed = whereUsed;
        this.pageCap = pageCap;
        this.maxRunMinutes = maxRunMinutes;
    }

    public List<String> projectNames() {
        List<String> names = new java.util.ArrayList<String>();
        for (ProjectSettings p : projects) {
            names.add(p.name);
        }
        return names;
    }

    /** The same settings with another version number (the optimistic-lock counter). */
    public InventorySettings withVersion(long newVersion) {
        return new InventorySettings(newVersion, title, description, pageParentPath, pageName, projects, schedule, publishEnabled,
                excludedGroups, whereUsed, pageCap, maxRunMinutes, hideHelpers, hiddenComponents, hiddenSuperTypes, detailSections);
    }

    /** The settings of an instance that has never been configured: nothing selected, nothing scheduled, nothing published. */
    public static InventorySettings initial() {
        return new InventorySettings(0, "Component Library", "", DEFAULT_PAGE_PARENT, DEFAULT_PAGE_NAME,
                Collections.<ProjectSettings>emptyList(), ScheduleSettings.OFF, false, Collections.<String>emptyList(),
                WhereUsedMode.PUBLISHED, DEFAULT_PAGE_CAP, DEFAULT_MAX_RUN_MINUTES);
    }
}
