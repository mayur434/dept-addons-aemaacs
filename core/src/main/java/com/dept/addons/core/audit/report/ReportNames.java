package com.dept.addons.core.audit.report;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * The name of the report file of a run, such as {@code Component-Audit-brand-a_brand-b-2026-11-30.xlsx}: letters, digits,
 * dot, underscore and hyphen only, and never longer than a file system takes.
 */
final class ReportNames {

    static final String PREFIX = "Component-Audit";
    /** The most characters the projects take in a name. */
    static final int MAX_PROJECTS_TEXT = 80;

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC);

    private ReportNames() {
    }

    /** @param date the day the content was read, or the run was started */
    static String base(List<String> projects, Instant date) {
        List<String> safe = new ArrayList<String>();
        for (String project : projects) {
            safe.add(project.replaceAll("[^A-Za-z0-9._-]+", "-"));
        }
        String names = String.join("_", safe);
        if (names.length() > MAX_PROJECTS_TEXT) {
            String first = safe.get(0).substring(0, Math.min(safe.get(0).length(), MAX_PROJECTS_TEXT - 12));
            names = safe.size() == 1 ? first : first + "-and-" + (safe.size() - 1) + "-more";
        }
        return PREFIX + (names.isEmpty() ? "" : "-" + names) + "-" + DAY.format(date);
    }
}
