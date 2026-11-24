package com.dept.addons.core.inventory.settings;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The settings as the console sends and receives them, bound to a plain object by Gson. Missing fields keep the default of
 * an unconfigured instance. The result still goes through {@link SettingsValidator} before anything is saved.
 */
public final class SettingsJson {

    private static final Gson GSON = new Gson();

    /** The request body could not be read as settings. The message is for the person using the console. */
    public static final class BadRequest extends Exception {
        private static final long serialVersionUID = 1L;

        BadRequest(String message) {
            super(message);
        }
    }

    /** The JSON shape. Public fields and defaults on purpose: Gson fills what is present and keeps the rest. */
    public static final class Dto {
        public long version;
        public String title = "";
        public String description = "";
        public String pageParentPath = InventorySettings.DEFAULT_PAGE_PARENT;
        public String pageName = InventorySettings.DEFAULT_PAGE_NAME;
        public boolean publishEnabled;
        public Schedule schedule = new Schedule();
        public List<String> excludedGroups = new ArrayList<String>();
        public String whereUsed = WhereUsedMode.PUBLISHED.name();
        public int pageCap = InventorySettings.DEFAULT_PAGE_CAP;
        public int maxRunMinutes = InventorySettings.DEFAULT_MAX_RUN_MINUTES;
        public boolean hideHelpers = true;
        public List<String> hiddenComponents = new ArrayList<String>();
        public List<String> hiddenSuperTypes = new ArrayList<String>();
        public List<String> detailSections = allSections();
        public List<Project> projects = new ArrayList<Project>();
    }

    public static final class Schedule {
        public boolean enabled;
        public String cron = ScheduleSettings.OFF.cron;
    }

    public static final class Project {
        public String name = "";
        public List<String> contentRoots = new ArrayList<String>();
        public List<String> damRoots = new ArrayList<String>();
        public List<String> confRoots = new ArrayList<String>();
    }

    private SettingsJson() {
    }

    private static List<String> allSections() {
        List<String> all = new ArrayList<String>();
        for (DetailSection s : DetailSection.values()) {
            all.add(s.key());
        }
        return all;
    }

    public static InventorySettings parse(String json) throws BadRequest {
        Dto d;
        try {
            d = GSON.fromJson(json, Dto.class);
        } catch (JsonParseException e) {
            throw new BadRequest("The settings are not valid: " + e.getMessage());
        }
        if (d == null) {
            throw new BadRequest("The settings are empty");
        }
        WhereUsedMode mode;
        try {
            mode = WhereUsedMode.valueOf(orElse(d.whereUsed, ""));
        } catch (IllegalArgumentException e) {
            throw new BadRequest("whereUsed must be PUBLISHED, ALL or COUNTS_ONLY");
        }
        Set<DetailSection> sections = EnumSet.noneOf(DetailSection.class);
        for (String name : d.detailSections == null ? allSections() : d.detailSections) {
            DetailSection section = DetailSection.of(name);
            if (section == null) {
                throw new BadRequest("detailSections may only contain business, authors and tech");
            }
            sections.add(section);
        }
        List<ProjectSettings> projects = new ArrayList<ProjectSettings>();
        for (Project p : d.projects == null ? new ArrayList<Project>() : d.projects) {
            if (p == null) {
                throw new BadRequest("A project entry is empty");
            }
            projects.add(new ProjectSettings(orElse(p.name, ""), orEmpty(p.contentRoots), orEmpty(p.damRoots), orEmpty(p.confRoots))
                    .withDefaults());
        }
        Schedule s = d.schedule == null ? new Schedule() : d.schedule;
        return new InventorySettings(d.version, orElse(d.title, ""), orElse(d.description, ""),
                orElse(d.pageParentPath, InventorySettings.DEFAULT_PAGE_PARENT), orElse(d.pageName, InventorySettings.DEFAULT_PAGE_NAME),
                projects, new ScheduleSettings(s.enabled, orElse(s.cron, ScheduleSettings.OFF.cron)), d.publishEnabled,
                orEmpty(d.excludedGroups), mode, d.pageCap, d.maxRunMinutes, d.hideHelpers, orEmpty(d.hiddenComponents),
                orEmpty(d.hiddenSuperTypes), sections);
    }

    public static Dto toDto(InventorySettings s) {
        Dto d = new Dto();
        d.version = s.version;
        d.title = s.title;
        d.description = s.description;
        d.pageParentPath = s.pageParentPath;
        d.pageName = s.pageName;
        d.publishEnabled = s.publishEnabled;
        d.schedule.enabled = s.schedule.enabled;
        d.schedule.cron = s.schedule.cron;
        d.excludedGroups = new ArrayList<String>(s.excludedGroups);
        d.whereUsed = s.whereUsed.name();
        d.pageCap = s.pageCap;
        d.maxRunMinutes = s.maxRunMinutes;
        d.hideHelpers = s.hideHelpers;
        d.hiddenComponents = new ArrayList<String>(s.hiddenComponents);
        d.hiddenSuperTypes = new ArrayList<String>(s.hiddenSuperTypes);
        d.detailSections = new ArrayList<String>();
        for (DetailSection section : s.detailSections) {
            d.detailSections.add(section.key());
        }
        for (ProjectSettings p : s.projects) {
            Project pd = new Project();
            pd.name = p.name;
            pd.contentRoots = new ArrayList<String>(p.contentRoots);
            pd.damRoots = new ArrayList<String>(p.damRoots);
            pd.confRoots = new ArrayList<String>(p.confRoots);
            d.projects.add(pd);
        }
        return d;
    }

    public static String toJson(InventorySettings s) {
        return GSON.toJson(toDto(s));
    }

    private static String orElse(String v, String fallback) {
        return v == null ? fallback : v;
    }

    private static List<String> orEmpty(List<String> v) {
        return v == null ? new ArrayList<String>() : v;
    }
}
