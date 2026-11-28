package com.dept.addons.core.inventory.snapshot;

import com.dept.addons.core.common.component.DialogField;
import com.dept.addons.core.common.util.Json;
import com.dept.addons.core.common.util.ResourceTypes;
import com.dept.addons.core.inventory.settings.DetailSection;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.apache.commons.codec.digest.DigestUtils;

/**
 * Turns the result of one run into the files that the library page reads.
 *
 * <pre>
 * library.json             every component with its dialog fields, the library's own settings and the state of each project
 * usage-&lt;project&gt;.json     the pages that use each component of one project
 * </pre>
 *
 * The names are fixed: the next run overwrites the files. {@code library.json} holds everything the listing and the detail page
 * need, so the page reads one file and always sees one generation. {@code schemaVersion} is MAJOR.MINOR: a minor change only adds
 * fields, and readers ignore fields they do not know.
 */
public final class SnapshotBuilder {

    public static final String SCHEMA_VERSION = "1.2";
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

        List<Object> rows = new ArrayList<Object>();
        for (ComponentEntry c : comps) {
            rows.add(component(c));
        }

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
        Map<String, byte[]> usage = new LinkedHashMap<String, byte[]>();
        for (Map.Entry<String, Map<String, Object>> e : usageByProject.entrySet()) {
            usage.put(usageFileName(e.getKey()), Json.bytes(e.getValue()));
        }

        Map<String, Object> m = new TreeMap<String, Object>();
        m.put("schemaVersion", SCHEMA_VERSION);
        m.put("generatedAt", DateTimeFormatter.ISO_INSTANT.format(in.generatedAt.truncatedTo(ChronoUnit.SECONDS)));
        Map<String, Object> gen = new TreeMap<String, Object>();
        gen.put("name", "dept-addons");
        gen.put("version", in.generatorVersion);
        m.put("generator", gen);
        Map<String, Object> lib = new TreeMap<String, Object>();
        lib.put("title", Redactor.clean(in.libraryTitle));
        lib.put("description", Redactor.clean(in.libraryDescription));
        lib.put("whereUsed", in.whereUsed);
        List<Object> sections = new ArrayList<Object>();
        for (DetailSection section : in.detailSections) {
            sections.add(section.key());
        }
        lib.put("detailSections", sections);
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
        m.put("components", rows);
        return new SnapshotFiles(Json.bytes(m), usage);
    }

    /** The name of a project's usage file. Project names are validated to letters, digits and {@code - _ .}, so names never collide. */
    public static String usageFileName(String project) {
        return "usage-" + project.replaceAll("[^A-Za-z0-9_.-]", "_") + ".json";
    }

    /** The key of a component: the project and the folder name, the same name that addresses its DAM folder. */
    static String key(ComponentEntry c) {
        return c.project + ":" + c.name;
    }

    static String normalise(String resourceType) {
        return ResourceTypes.normalise(resourceType);
    }

    /** One component: what the listing needs and what its detail page needs, in one object. */
    private static Map<String, Object> component(ComponentEntry c) {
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
        r.put("hasDialog", c.hasDialog);
        r.put("documented", c.documented);
        r.put("qualityScore", c.qualityScore);
        r.put("qualityGrade", c.qualityGrade);
        r.put("usageCount", c.usageCount);
        r.put("createdAt", c.createdAt);
        r.put("updatedAt", c.updatedAt);
        r.putAll(detail(c));
        return r;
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
            fields.add(field(f));
        }
        d.put("dialog", fields);
        d.put("tech", tech(c.tech));
        return d;
    }

    /** One dialog field with everything the detail page shows; every text goes through the redactor. */
    private static Map<String, Object> field(DialogField f) {
        Map<String, Object> o = new TreeMap<String, Object>();
        o.put("name", f.name);
        o.put("label", Redactor.clean(f.label));
        o.put("type", f.type);
        o.put("required", f.required);
        o.put("tab", Redactor.clean(f.tab));
        o.put("description", Redactor.clean(f.description));
        o.put("dataType", f.dataType);
        o.put("dataTypeDeclared", f.dataTypeDeclared);
        o.put("defaultValue", Redactor.clean(f.defaultValue));
        o.put("validation", Redactor.clean(f.validation));
        o.put("placeholder", Redactor.clean(f.placeholder));
        o.put("limits", Redactor.clean(f.limits));
        o.put("multiple", f.multiple);
        List<Object> options = new ArrayList<Object>();
        for (DialogField.Option op : f.options) {
            Map<String, Object> m = new TreeMap<String, Object>();
            m.put("text", Redactor.clean(op.text));
            m.put("value", Redactor.clean(op.value));
            m.put("selected", op.selected);
            options.add(m);
        }
        o.put("options", options);
        return o;
    }

    /** What the component's own definition says; every text goes through the redactor, repository paths are resource types. */
    private static Map<String, Object> tech(ComponentTech t) {
        Map<String, Object> o = new TreeMap<String, Object>();
        List<Object> chain = new ArrayList<Object>();
        for (ComponentTech.ChainNode n : t.chain) {
            Map<String, Object> m = new TreeMap<String, Object>();
            m.put("resourceType", n.resourceType);
            m.put("title", Redactor.clean(n.title));
            m.put("description", Redactor.clean(n.description));
            m.put("origin", n.origin);
            m.put("originName", n.originName);
            m.put("group", Redactor.clean(n.group));
            m.put("container", n.container);
            m.put("ownDialog", n.ownDialog);
            m.put("ownDesignDialog", n.ownDesignDialog);
            m.put("ownEditConfig", n.ownEditConfig);
            m.put("scripts", new ArrayList<Object>(n.scripts));
            m.put("clientLibraries", new ArrayList<Object>(n.clientLibraries));
            m.put("unresolvedSuperType", n.unresolvedSuperType);
            chain.add(m);
        }
        o.put("chain", chain);
        o.put("allowedParents", new ArrayList<Object>(t.allowedParents));
        o.put("allowedChildren", new ArrayList<Object>(t.allowedChildren));
        o.put("inplaceEditing", t.inplaceEditing);
        o.put("htmlTag", Redactor.clean(t.htmlTag));
        o.put("cellName", Redactor.clean(t.cellName));
        o.put("noDecoration", t.noDecoration);
        o.put("dialogFrom", t.dialogFrom);
        o.put("designDialogFrom", t.designDialogFrom);
        o.put("editConfig", pairs(t.editConfig));
        o.put("properties", pairs(t.properties));
        List<Object> parts = new ArrayList<Object>();
        for (ComponentTech.Part p : t.parts) {
            Map<String, Object> m = new TreeMap<String, Object>();
            m.put("name", p.name);
            m.put("kind", p.kind);
            m.put("detail", Redactor.clean(p.detail));
            parts.add(m);
        }
        o.put("parts", parts);
        List<Object> design = new ArrayList<Object>();
        for (DialogField f : t.designFields) {
            design.add(field(f));
        }
        o.put("designFields", design);
        return o;
    }

    private static List<Object> pairs(List<ComponentTech.NameValue> list) {
        List<Object> out = new ArrayList<Object>();
        for (ComponentTech.NameValue p : list) {
            Map<String, Object> m = new TreeMap<String, Object>();
            m.put("name", p.name);
            m.put("value", Redactor.clean(p.value));
            out.add(m);
        }
        return out;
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

    static String hash(byte[] bytes) {
        return DigestUtils.sha256Hex(bytes).substring(0, HASH_LENGTH);
    }

    /** SHA-256 of a text, as hex: used for the settings hash recorded in the manifest. */
    public static String sha256(String text) {
        return hash(text.getBytes(StandardCharsets.UTF_8));
    }
}
