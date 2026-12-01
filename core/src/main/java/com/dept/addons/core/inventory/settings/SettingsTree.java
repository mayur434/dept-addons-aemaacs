package com.dept.addons.core.inventory.settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The settings as the repository stores them: a flat set of properties on one node plus one child node per project. Kept
 * as plain maps (values are String, Long, Boolean or String[]) so the conversion in both directions is tested without a
 * repository; {@code SettingsStore} only passes these maps to and from the shared settings store.
 */
public final class SettingsTree {

    /** Top-level properties. */
    public final Map<String, Object> properties;
    /** Project name to its properties, in selection order. */
    public final Map<String, Map<String, Object>> projects;

    public SettingsTree(Map<String, Object> properties, Map<String, Map<String, Object>> projects) {
        this.properties = properties;
        this.projects = projects;
    }

    public static SettingsTree of(InventorySettings s) {
        Map<String, Object> p = new LinkedHashMap<String, Object>();
        p.put("version", Long.valueOf(s.version));
        p.put("title", s.title);
        p.put("description", s.description);
        p.put("pageParentPath", s.pageParentPath);
        p.put("pageName", s.pageName);
        p.put("publishEnabled", Boolean.valueOf(s.publishEnabled));
        p.put("scheduleEnabled", Boolean.valueOf(s.schedule.enabled));
        p.put("scheduleCron", s.schedule.cron);
        p.put("excludedGroups", s.excludedGroups.toArray(new String[0]));
        p.put("whereUsed", s.whereUsed.name());
        p.put("pageCap", Long.valueOf(s.pageCap));
        p.put("maxRunMinutes", Long.valueOf(s.maxRunMinutes));
        p.put("hideHelpers", Boolean.valueOf(s.hideHelpers));
        p.put("hiddenComponents", s.hiddenComponents.toArray(new String[0]));
        p.put("hiddenSuperTypes", s.hiddenSuperTypes.toArray(new String[0]));
        List<String> sections = new ArrayList<String>();
        for (DetailSection section : s.detailSections) {
            sections.add(section.key());
        }
        p.put("detailSections", sections.toArray(new String[0]));
        Map<String, Map<String, Object>> projects = new LinkedHashMap<String, Map<String, Object>>();
        for (ProjectSettings ps : s.projects) {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("contentRoots", ps.contentRoots.toArray(new String[0]));
            m.put("damRoots", ps.damRoots.toArray(new String[0]));
            m.put("confRoots", ps.confRoots.toArray(new String[0]));
            projects.put(ps.name, m);
        }
        return new SettingsTree(p, projects);
    }

    /** Reads settings back; anything missing or of the wrong type falls back to the default of an unconfigured instance. */
    public InventorySettings toSettings() {
        InventorySettings d = InventorySettings.initial();
        List<ProjectSettings> list = new ArrayList<ProjectSettings>();
        for (Map.Entry<String, Map<String, Object>> e : projects.entrySet()) {
            Map<String, Object> m = e.getValue();
            list.add(new ProjectSettings(e.getKey(), strings(m.get("contentRoots")), strings(m.get("damRoots")),
                    strings(m.get("confRoots"))));
        }
        WhereUsedMode mode = d.whereUsed;
        Object w = properties.get("whereUsed");
        if (w instanceof String) {
            try {
                mode = WhereUsedMode.valueOf((String) w);
            } catch (IllegalArgumentException ignored) {
                mode = d.whereUsed;
            }
        }
        return new InventorySettings(
                number(properties.get("version"), 0), text(properties.get("title"), d.title), text(properties.get("description"), d.description),
                text(properties.get("pageParentPath"), d.pageParentPath), text(properties.get("pageName"), d.pageName), list,
                new ScheduleSettings(bool(properties.get("scheduleEnabled")), text(properties.get("scheduleCron"), d.schedule.cron)),
                bool(properties.get("publishEnabled")),
                properties.containsKey("excludedGroups") ? strings(properties.get("excludedGroups")) : d.excludedGroups, mode,
                (int) number(properties.get("pageCap"), d.pageCap), (int) number(properties.get("maxRunMinutes"), d.maxRunMinutes),
                properties.containsKey("hideHelpers") ? bool(properties.get("hideHelpers")) : d.hideHelpers,
                strings(properties.get("hiddenComponents")), strings(properties.get("hiddenSuperTypes")), sections());
    }

    /** The saved sections; a node saved before the option existed has none stored and shows all three. */
    private Set<DetailSection> sections() {
        if (!properties.containsKey("detailSections")) {
            return EnumSet.allOf(DetailSection.class);
        }
        Set<DetailSection> out = EnumSet.noneOf(DetailSection.class);
        for (String name : strings(properties.get("detailSections"))) {
            DetailSection s = DetailSection.of(name);
            if (s != null) {
                out.add(s);
            }
        }
        return out;
    }

    private static String text(Object o, String fallback) {
        return o instanceof String ? (String) o : fallback;
    }

    private static boolean bool(Object o) {
        return o instanceof Boolean && ((Boolean) o).booleanValue();
    }

    private static long number(Object o, long fallback) {
        return o instanceof Number ? ((Number) o).longValue() : fallback;
    }

    private static List<String> strings(Object o) {
        if (o instanceof String[]) {
            List<String> out = new ArrayList<String>();
            for (String s : (String[]) o) {
                if (s != null) {
                    out.add(s);
                }
            }
            return out;
        }
        if (o instanceof String) {
            return Collections.singletonList((String) o);
        }
        return new ArrayList<String>();
    }
}
