package com.dept.addons.core.inventory.settings;

import com.dept.addons.core.inventory.cron.ScheduleCheck;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates the settings before they are saved and again before every run (settings are repository content and may
 * have been edited by other means). Returns every problem found, not just the first.
 */
public final class SettingsValidator {

    public static final Duration MIN_REFRESH_INTERVAL = Duration.ofHours(1);

    static final Pattern PROJECT_NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}");
    static final Pattern PAGE_NAME = Pattern.compile("[a-z0-9][a-z0-9-]{0,63}");
    static final int MAX_TITLE = 120;
    static final int MAX_DESCRIPTION = 1000;
    static final int MAX_ROOTS_PER_KIND = 20;
    static final int MAX_NAMES = 200;

    private SettingsValidator() {
    }

    /** True when the text is acceptable as a project name (an {@code /apps} folder name). */
    public static boolean isProjectName(String name) {
        return name != null && PROJECT_NAME.matcher(name).matches() && !name.contains("..");
    }

    public static List<ValidationIssue> validate(InventorySettings s, ZoneId zone, Instant now) {
        List<ValidationIssue> out = new ArrayList<ValidationIssue>();
        text(out, "title", s.title, MAX_TITLE, true);
        text(out, "description", s.description, MAX_DESCRIPTION, false);

        String parent = PathPolicy.check(s.pageParentPath, PathPolicy.Kind.PAGE_PARENT);
        if (parent != null) {
            out.add(new ValidationIssue("pageParentPath", "path", parent));
        }
        if (s.pageName == null || !PAGE_NAME.matcher(s.pageName).matches()) {
            out.add(new ValidationIssue("pageName", "name",
                    "Use small letters, numbers and dashes only. Up to 64 characters. Do not start with a dash."));
        }

        if (s.projects.isEmpty()) {
            out.add(new ValidationIssue("projects", "required", "Add at least one project."));
        }
        if (s.projects.size() > InventorySettings.MAX_PROJECTS) {
            out.add(new ValidationIssue("projects", "too-many", "You can add up to " + InventorySettings.MAX_PROJECTS + " projects."));
        }
        Set<String> seen = new HashSet<String>();
        for (int i = 0; i < s.projects.size(); i++) {
            project(out, "projects[" + i + "]", s.projects.get(i), seen);
        }

        if (s.pageCap < 1 || s.pageCap > 5000) {
            out.add(new ValidationIssue("pageCap", "range", "Enter a number from 1 to 5000."));
        }
        if (s.maxRunMinutes < 1 || s.maxRunMinutes > 240) {
            out.add(new ValidationIssue("maxRunMinutes", "range", "Enter a number of minutes from 1 to 240."));
        }
        for (String g : s.excludedGroups) {
            if (g == null || g.isEmpty() || g.length() > 100 || containsControl(g)) {
                out.add(new ValidationIssue("excludedGroups", "value", "A group name is empty, too long, or has a character that is not allowed."));
                break;
            }
        }
        names(out, "hiddenComponents", s.hiddenComponents);
        names(out, "hiddenSuperTypes", s.hiddenSuperTypes);
        if (s.detailSections.isEmpty()) {
            out.add(new ValidationIssue("detailSections", "required", "Tick at least one section."));
        }
        if (s.schedule.enabled) {
            ScheduleCheck c = ScheduleCheck.check(s.schedule.cron, zone, now, MIN_REFRESH_INTERVAL, 3);
            for (String e : c.errors()) {
                out.add(new ValidationIssue("schedule.cron", "cron", "The schedule is not valid: " + e));
            }
        }
        return out;
    }

    private static void names(List<ValidationIssue> out, String field, List<String> values) {
        if (values.size() > MAX_NAMES) {
            out.add(new ValidationIssue(field, "too-many", "You can add up to " + MAX_NAMES + " entries."));
        }
        for (String v : values) {
            if (v == null || v.trim().isEmpty() || v.length() > 200 || containsControl(v) || v.contains("..")) {
                out.add(new ValidationIssue(field, "value", "An entry is empty, too long, or has a character that is not allowed."));
                break;
            }
        }
    }

    private static void project(List<ValidationIssue> out, String field, ProjectSettings p, Set<String> seen) {
        if (p.name == null || !PROJECT_NAME.matcher(p.name).matches() || p.name.contains("..")) {
            out.add(new ValidationIssue(field + ".name", "name", "A project name can only have letters, numbers and - _ ."));
            return;
        }
        if (!seen.add(p.name.toLowerCase(Locale.ROOT))) {
            out.add(new ValidationIssue(field + ".name", "duplicate", "The project '" + p.name + "' is picked twice. Remove one."));
        }
        if (PlatformFolders.isPlatform(p.name)) {
            out.add(new ValidationIssue(field + ".name", "platform", "'" + p.name + "' is a system folder, not a project."));
        }
        roots(out, field + ".contentRoots", p.contentRoots, PathPolicy.Kind.CONTENT);
        roots(out, field + ".damRoots", p.damRoots, PathPolicy.Kind.DAM);
        roots(out, field + ".confRoots", p.confRoots, PathPolicy.Kind.CONF);
    }

    private static void roots(List<ValidationIssue> out, String field, List<String> roots, PathPolicy.Kind kind) {
        if (roots.isEmpty()) {
            out.add(new ValidationIssue(field, "required", "Choose at least one folder."));
            return;
        }
        if (roots.size() > MAX_ROOTS_PER_KIND) {
            out.add(new ValidationIssue(field, "too-many", "You can choose up to " + MAX_ROOTS_PER_KIND + " folders."));
        }
        Set<String> seen = new HashSet<String>();
        for (String r : roots) {
            String msg = PathPolicy.check(r, kind);
            if (msg != null) {
                out.add(new ValidationIssue(field, "path", r + ": " + msg));
            } else if (!seen.add(r)) {
                out.add(new ValidationIssue(field, "duplicate", r + " is chosen twice."));
            }
        }
    }

    private static void text(List<ValidationIssue> out, String field, String v, int max, boolean required) {
        if (v == null || v.trim().isEmpty()) {
            if (required) {
                out.add(new ValidationIssue(field, "required", "Please enter a value."));
            }
            return;
        }
        if (v.length() > max) {
            out.add(new ValidationIssue(field, "length", "Use at most " + max + " characters."));
        }
        if (containsControl(v)) {
            out.add(new ValidationIssue(field, "characters", "This has a character that is not allowed."));
        }
    }

    private static boolean containsControl(String v) {
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c < 0x20 && c != '\n' && c != '\t') {
                return true;
            }
        }
        return false;
    }
}
