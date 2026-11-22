package com.dept.addons.core.inventory.settings;

import com.dept.addons.core.inventory.snapshot.Json;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The settings as the console sends and receives them. Parsing is strict about shape (a wrong type is an error with a
 * message, never a silent default) and the result still goes through {@link SettingsValidator} before anything is saved.
 */
public final class SettingsJson {

    /** The request body could not be read as settings. The message is for the person using the console. */
    public static final class BadRequest extends Exception {
        private static final long serialVersionUID = 1L;

        BadRequest(String message) {
            super(message);
        }
    }

    private SettingsJson() {
    }

    public static InventorySettings parse(String json) throws BadRequest {
        JsonObject o;
        try {
            JsonElement e = new JsonParser().parse(json);
            if (!e.isJsonObject()) {
                throw new BadRequest("The settings must be a JSON object");
            }
            o = e.getAsJsonObject();
        } catch (com.google.gson.JsonParseException ex) {
            throw new BadRequest("The settings are not valid JSON");
        }
        InventorySettings d = InventorySettings.initial();
        List<ProjectSettings> projects = new ArrayList<ProjectSettings>();
        for (JsonElement pe : array(o, "projects")) {
            if (!pe.isJsonObject()) {
                throw new BadRequest("Each project must be an object");
            }
            JsonObject po = pe.getAsJsonObject();
            projects.add(new ProjectSettings(string(po, "name", ""), strings(po, "contentRoots"), strings(po, "damRoots"),
                    strings(po, "confRoots")));
        }
        JsonObject sched = o.has("schedule") && o.get("schedule").isJsonObject() ? o.getAsJsonObject("schedule") : new JsonObject();
        WhereUsedMode mode;
        try {
            mode = WhereUsedMode.valueOf(string(o, "whereUsed", d.whereUsed.name()));
        } catch (IllegalArgumentException ex) {
            throw new BadRequest("whereUsed must be PUBLISHED, ALL or COUNTS_ONLY");
        }
        return new InventorySettings(longValue(o, "version", 0), string(o, "title", ""), string(o, "description", ""),
                string(o, "pageParentPath", d.pageParentPath), string(o, "pageName", d.pageName), projects,
                new ScheduleSettings(bool(sched, "enabled"), string(sched, "cron", d.schedule.cron)), bool(o, "publishEnabled"),
                strings(o, "excludedGroups"), mode, (int) longValue(o, "pageCap", d.pageCap),
                (int) longValue(o, "maxRunMinutes", d.maxRunMinutes));
    }

    public static Map<String, Object> toMap(InventorySettings s) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("version", Long.valueOf(s.version));
        m.put("title", s.title);
        m.put("description", s.description);
        m.put("pageParentPath", s.pageParentPath);
        m.put("pageName", s.pageName);
        m.put("publishEnabled", Boolean.valueOf(s.publishEnabled));
        Map<String, Object> sched = new LinkedHashMap<String, Object>();
        sched.put("enabled", Boolean.valueOf(s.schedule.enabled));
        sched.put("cron", s.schedule.cron);
        m.put("schedule", sched);
        m.put("excludedGroups", new ArrayList<Object>(s.excludedGroups));
        m.put("whereUsed", s.whereUsed.name());
        m.put("pageCap", Long.valueOf(s.pageCap));
        m.put("maxRunMinutes", Long.valueOf(s.maxRunMinutes));
        List<Object> projects = new ArrayList<Object>();
        for (ProjectSettings p : s.projects) {
            Map<String, Object> pm = new LinkedHashMap<String, Object>();
            pm.put("name", p.name);
            pm.put("contentRoots", new ArrayList<Object>(p.contentRoots));
            pm.put("damRoots", new ArrayList<Object>(p.damRoots));
            pm.put("confRoots", new ArrayList<Object>(p.confRoots));
            projects.add(pm);
        }
        m.put("projects", projects);
        return m;
    }

    public static String toJson(InventorySettings s) {
        return Json.write(toMap(s));
    }

    private static JsonArray array(JsonObject o, String key) throws BadRequest {
        if (!o.has(key) || o.get(key).isJsonNull()) {
            return new JsonArray();
        }
        if (!o.get(key).isJsonArray()) {
            throw new BadRequest(key + " must be a list");
        }
        return o.getAsJsonArray(key);
    }

    private static List<String> strings(JsonObject o, String key) throws BadRequest {
        List<String> out = new ArrayList<String>();
        for (JsonElement e : array(o, key)) {
            if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) {
                throw new BadRequest(key + " must be a list of text values");
            }
            out.add(e.getAsString());
        }
        return out;
    }

    private static String string(JsonObject o, String key, String fallback) throws BadRequest {
        if (!o.has(key) || o.get(key).isJsonNull()) {
            return fallback;
        }
        JsonElement e = o.get(key);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) {
            throw new BadRequest(key + " must be text");
        }
        return e.getAsString();
    }

    private static boolean bool(JsonObject o, String key) throws BadRequest {
        if (!o.has(key) || o.get(key).isJsonNull()) {
            return false;
        }
        JsonElement e = o.get(key);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isBoolean()) {
            throw new BadRequest(key + " must be true or false");
        }
        return e.getAsBoolean();
    }

    private static long longValue(JsonObject o, String key, long fallback) throws BadRequest {
        if (!o.has(key) || o.get(key).isJsonNull()) {
            return fallback;
        }
        JsonElement e = o.get(key);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) {
            throw new BadRequest(key + " must be a number");
        }
        return e.getAsLong();
    }
}
