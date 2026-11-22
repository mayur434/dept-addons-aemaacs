package com.dept.addons.core.inventory.snapshot;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Turns the result of one run into the snapshot files that Publish serves.
 *
 * <pre>
 * manifest.json            mutable, written last: schema version, counts, statuses, and the names of the files below
 * catalog.&lt;hash&gt;.json      the list the library opens on (one compact row per component)
 * detail-NN.&lt;hash&gt;.json    description, super type and dialog fields, in shards of about 200 KB
 * usage-&lt;project&gt;.&lt;hash&gt;.json   the pages that use each component, per project
 * </pre>
 *
 * The hash is part of the file name, so a CDN or Dispatcher may cache the data files for ever; only the manifest needs a
 * short lifetime. {@code schemaVersion} is MAJOR.MINOR: a minor change only adds fields, and the front end ignores fields
 * it does not know, so code and data can be upgraded independently.
 */
public final class SnapshotBuilder {

    public static final String SCHEMA_VERSION = "1.0";
    static final int SHARD_TARGET_BYTES = 200_000;
    static final int HASH_LENGTH = 16;

    private SnapshotBuilder() {
    }

    public static SnapshotFiles build(SnapshotInput in) {
        List<ComponentEntry> comps = new ArrayList<ComponentEntry>(in.components);
        Collections.sort(comps, new Comparator<ComponentEntry>() {
            @Override
            public int compare(ComponentEntry a, ComponentEntry b) {
                return key(a).compareTo(key(b));
            }
        });
        Map<String, byte[]> data = new LinkedHashMap<String, byte[]>();

        // detail shards first, so the catalog can point at them
        List<Map<String, Object>> shards = new ArrayList<Map<String, Object>>();
        Map<String, Integer> shardOf = new HashMap<String, Integer>();
        Map<String, Object> current = new TreeMap<String, Object>();
        int currentBytes = 0;
        for (ComponentEntry c : comps) {
            Map<String, Object> d = detail(c);
            int size = Json.bytes(d).length;
            if (!current.isEmpty() && currentBytes + size > SHARD_TARGET_BYTES) {
                shards.add(current);
                current = new TreeMap<String, Object>();
                currentBytes = 0;
            }
            current.put(key(c), d);
            shardOf.put(key(c), shards.size());
            currentBytes += size;
        }
        if (!current.isEmpty()) {
            shards.add(current);
        }
        List<Object> detailNames = new ArrayList<Object>();
        for (int i = 0; i < shards.size(); i++) {
            byte[] bytes = Json.bytes(shards.get(i));
            String name = String.format("detail-%02d.%s.json", i, hash(bytes));
            data.put(name, bytes);
            detailNames.add(name);
        }

        // catalog: one compact row per component, enough for the listing, filters, search, sort and facets
        List<Object> rows = new ArrayList<Object>();
        for (ComponentEntry c : comps) {
            Map<String, Object> r = new TreeMap<String, Object>();
            r.put("key", key(c));
            r.put("project", c.project);
            r.put("name", c.name);
            r.put("resourceType", normalise(c.resourceType));
            r.put("title", Redactor.clean(c.title));
            r.put("description", Redactor.clean(c.description));
            r.put("group", Redactor.clean(c.group));
            r.put("category", Redactor.clean(c.category));
            r.put("categoryKey", c.categoryKey);
            r.put("subCategory", Redactor.clean(c.subCategory));
            r.put("superType", c.superType.isEmpty() ? "" : normalise(c.superType));
            r.put("owner", Redactor.clean(c.owner));
            r.put("status", Redactor.clean(c.status));
            r.put("hasDialog", c.hasDialog);
            r.put("documented", c.documented);
            r.put("qualityScore", c.qualityScore);
            r.put("qualityGrade", c.qualityGrade);
            r.put("usageCount", c.usageCount);
            r.put("createdAt", c.createdAt);
            r.put("updatedAt", c.updatedAt);
            r.put("shard", shardOf.get(key(c)));
            rows.add(r);
        }
        Map<String, Object> catalog = new TreeMap<String, Object>();
        catalog.put("components", rows);
        byte[] catalogBytes = Json.bytes(catalog);
        String catalogName = "catalog." + hash(catalogBytes) + ".json";
        data.put(catalogName, catalogBytes);

        // usage, per project
        Map<String, Map<String, Object>> usageByProject = new TreeMap<String, Map<String, Object>>();
        for (ComponentEntry c : comps) {
            if (c.pages.isEmpty()) {
                continue;
            }
            List<Object> pages = new ArrayList<Object>();
            for (PageRef p : c.pages) {
                pages.add(page(p));
            }
            Map<String, Object> u = usageByProject.get(c.project);
            if (u == null) {
                u = new TreeMap<String, Object>();
                usageByProject.put(c.project, u);
            }
            Map<String, Object> entry = new TreeMap<String, Object>();
            entry.put("total", c.usageCount);
            entry.put("pages", pages);
            u.put(key(c), entry);
        }
        Map<String, Object> usageNames = new TreeMap<String, Object>();
        for (Map.Entry<String, Map<String, Object>> e : usageByProject.entrySet()) {
            byte[] bytes = Json.bytes(e.getValue());
            String name = "usage-" + safeName(e.getKey()) + "." + hash(bytes) + ".json";
            data.put(name, bytes);
            usageNames.put(e.getKey(), name);
        }

        // manifest, last
        Map<String, Object> m = new TreeMap<String, Object>();
        m.put("schemaVersion", SCHEMA_VERSION);
        m.put("generatedAt", DateTimeFormatter.ISO_INSTANT.format(in.generatedAt.truncatedTo(ChronoUnit.SECONDS)));
        Map<String, Object> gen = new TreeMap<String, Object>();
        gen.put("name", "dept-addons");
        gen.put("version", in.generatorVersion);
        gen.put("flavour", in.flavour);
        m.put("generator", gen);
        Map<String, Object> lib = new TreeMap<String, Object>();
        lib.put("title", Redactor.clean(in.libraryTitle));
        lib.put("description", Redactor.clean(in.libraryDescription));
        lib.put("whereUsed", in.whereUsed);
        m.put("library", lib);
        m.put("settingsHash", in.settingsHash);
        m.put("componentCount", comps.size());
        List<Object> projects = new ArrayList<Object>();
        for (ProjectStatus p : in.projects) {
            Map<String, Object> ps = new TreeMap<String, Object>();
            ps.put("name", p.project);
            ps.put("state", p.state.name().toLowerCase(java.util.Locale.ROOT));
            ps.put("components", p.components);
            ps.put("message", Redactor.clean(p.message));
            ps.put("assetRoot", assetRoot(p.assetRoot));
            projects.add(ps);
        }
        m.put("projects", projects);
        Map<String, Object> files = new TreeMap<String, Object>();
        files.put("catalog", catalogName);
        files.put("details", detailNames);
        files.put("usage", usageNames);
        m.put("files", files);
        return new SnapshotFiles(data, Json.bytes(m));
    }

    /** The key of a component: the project and the folder name, the same name that addresses its DAM folder. */
    static String key(ComponentEntry c) {
        return c.project + ":" + c.name;
    }

    static String normalise(String resourceType) {
        return ResourceTypes.normalise(resourceType);
    }

    private static Map<String, Object> detail(ComponentEntry c) {
        Map<String, Object> d = new TreeMap<String, Object>();
        d.put("container", c.container);
        d.put("dialogInherited", c.dialogInherited);
        d.put("hasEditConfig", c.hasEditConfig);
        d.put("hasDesignDialog", c.hasDesignDialog);
        d.put("version", Redactor.clean(c.version));
        List<Object> tags = new ArrayList<Object>();
        for (String t : c.tags) {
            tags.add(Redactor.clean(t));
        }
        d.put("tags", tags);
        List<Object> missing = new ArrayList<Object>();
        for (String m : c.qualityMissing) {
            missing.add(m);
        }
        d.put("qualityMissing", missing);
        List<Object> fields = new ArrayList<Object>();
        for (DialogField f : c.dialog) {
            Map<String, Object> o = new TreeMap<String, Object>();
            o.put("name", f.name);
            o.put("label", Redactor.clean(f.label));
            o.put("type", f.type);
            o.put("required", f.required);
            fields.add(o);
        }
        d.put("dialog", fields);
        return d;
    }

    private static Map<String, Object> page(PageRef p) {
        if (p.path == null || !p.path.startsWith("/content/") || p.path.startsWith("/content/dam/") || p.path.contains("..")) {
            throw new IllegalArgumentException("A page reference must be a page under /content: " + p.path);
        }
        Map<String, Object> o = new TreeMap<String, Object>();
        o.put("path", p.path);
        o.put("title", Redactor.clean(p.title));
        return o;
    }

    private static String assetRoot(String t) {
        if (t == null || !t.startsWith("/content/dam/") || t.contains("..")) {
            throw new IllegalArgumentException("The asset root must be a folder under /content/dam: " + t);
        }
        return t;
    }

    private static String safeName(String project) {
        return project.replaceAll("[^A-Za-z0-9_-]", "_");
    }

    static String hash(byte[] bytes) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder b = new StringBuilder();
            for (byte x : d) {
                b.append(String.format("%02x", x));
            }
            return b.substring(0, HASH_LENGTH);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** SHA-256 of a text, as hex: used for the settings hash recorded in the manifest. */
    public static String sha256(String text) {
        return hash(text.getBytes(StandardCharsets.UTF_8));
    }
}
