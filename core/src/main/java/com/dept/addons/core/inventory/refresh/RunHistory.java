package com.dept.addons.core.inventory.refresh;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceUtil;

/** The last few run records under {@code /var/dept-addons/component-inventory/runs}, each one JSON text (Gson). */
public final class RunHistory {

    public static final String ROOT = "/var/dept-addons/component-inventory/runs";
    static final int KEEP = 20;
    private static final Gson GSON = new Gson();

    private RunHistory() {
    }

    public static void save(ResourceResolver resolver, RunRecord record) throws PersistenceException {
        Resource folder = ResourceUtil.getOrCreateResource(resolver, ROOT, "sling:Folder", "sling:Folder", false);
        Map<String, Object> props = new LinkedHashMap<String, Object>();
        props.put("jcr:primaryType", "nt:unstructured");
        props.put("state", record.state);
        props.put("startedAt", record.startedAt);
        props.put("json", GSON.toJson(record));
        Resource existing = folder.getChild(record.id);
        if (existing != null) {
            resolver.delete(existing);
        }
        resolver.create(folder, record.id, props);
        List<String> names = names(folder);
        for (int i = 0; i < names.size() - KEEP; i++) { // oldest first: ids start with the time of the run
            Resource old = folder.getChild(names.get(i));
            if (old != null) {
                resolver.delete(old);
            }
        }
        resolver.commit();
    }

    /** The newest records first. */
    public static List<RunRecord> latest(ResourceResolver resolver, int limit) {
        List<RunRecord> out = new ArrayList<RunRecord>();
        Resource folder = resolver.getResource(ROOT);
        if (folder == null) {
            return out;
        }
        List<String> names = names(folder);
        Collections.reverse(names);
        for (String n : names) {
            if (out.size() >= limit) {
                break;
            }
            String json = folder.getChild(n).getValueMap().get("json", String.class);
            try {
                RunRecord r = json == null ? null : GSON.fromJson(json, RunRecord.class);
                if (r != null) {
                    out.add(r);
                }
            } catch (JsonParseException ignored) {
                // a damaged record is skipped, the rest are still shown
            }
        }
        return out;
    }

    private static List<String> names(Resource folder) {
        List<String> names = new ArrayList<String>();
        for (Resource c : folder.getChildren()) {
            names.add(c.getName());
        }
        Collections.sort(names);
        return names;
    }
}
