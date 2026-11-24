package com.dept.addons.core.inventory.site;

import com.dept.addons.core.inventory.settings.DetailSection;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The data block the library page carries: every component in the shape the extension's script reads (so its listing, search,
 * facets and detail view work unchanged), built on the server from the snapshot and the live DAM files, and written into the page.
 * The browser therefore makes no second request, and no Dispatcher rule is needed for a JSON file.
 *
 * <p>A component's {@code name} is its project and folder, so two projects may both have {@code content/hero}; it is also the
 * detail address (the page address, then the name as the suffix). With more than one project the category is prefixed with the
 * project. The listing carries a thumbnail and the number of example images for each component; the one being viewed also
 * carries its page list, its README text and its gallery.
 */
public final class LibraryBootstrap {

    private LibraryBootstrap() {
    }

    /**
     * @param data     the snapshot
     * @param assets   live DAM files
     * @param selected the {@code name} from the address suffix, or null for the listing
     * @param author   whether this is an Author instance (adds "not published" marks and editor links)
     * @param usage    page lists, read for the selected component only
     */
    public static Map<String, Object> build(SnapshotData data, AssetSource assets, UsageSource usage, String selected, boolean author) {
        boolean multi = data.document.projects.size() > 1;
        Set<String> sections = sections(data);
        List<Object> components = new ArrayList<Object>();
        Map<String, Integer> categories = new TreeMap<String, Integer>();
        int qualityTotal = 0;
        for (SnapshotData.Component row : data.components) {
            String id = row.project + "/" + row.name;
            boolean isSelected = id.equals(selected);
            Map<String, Object> c = component(data, row, id, multi, sections, assets, isSelected, usage);
            components.add(c);
            String category = String.valueOf(c.get("category"));
            Integer n = categories.get(category);
            categories.put(category, n == null ? 1 : n + 1);
            qualityTotal += row.qualityScore;
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("generatedAt", Long.valueOf(parseMillis(data.document.generatedAt)));
        out.put("sections", new ArrayList<Object>(sections));
        out.put("total", Integer.valueOf(components.size()));
        out.put("author", Boolean.valueOf(author));
        out.put("averageQualityScore", Integer.valueOf(components.isEmpty() ? 0 : Math.round((float) qualityTotal / components.size())));
        out.put("categories", categories);
        out.put("components", components);
        out.put("whereUsed", data.library().whereUsed);
        return out;
    }

    /**
     * The detail sections this library carries, in the order business, authors, tech. A section the console switched off is not
     * only hidden: its data is left out of the page, so it cannot be read from the page source.
     */
    static Set<String> sections(SnapshotData data) {
        Set<String> chosen = new HashSet<String>();
        for (String s : data.library().detailSections) {
            DetailSection section = DetailSection.of(s);
            if (section != null) {
                chosen.add(section.key());
            }
        }
        Set<String> ordered = new LinkedHashSet<String>();
        for (DetailSection s : DetailSection.values()) {
            if (chosen.contains(s.key())) {
                ordered.add(s.key());
            }
        }
        return ordered;
    }

    /** The data block when there is no snapshot: the page shows the reason instead of an empty library. */
    public static Map<String, Object> problem(String message) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("problem", message);
        out.put("components", new ArrayList<Object>());
        out.put("categories", new TreeMap<String, Integer>());
        out.put("total", Integer.valueOf(0));
        return out;
    }

    /** Resolves the page list of the component being viewed. */
    public interface UsageSource {
        SnapshotData.Usage of(SnapshotData.Component row);
    }

    private static Map<String, Object> component(SnapshotData data, SnapshotData.Component row, String id, boolean multi,
            Set<String> sections, AssetSource assets, boolean selected, UsageSource usage) {
        SnapshotData.Component detail = row;
        boolean business = sections.contains(DetailSection.BUSINESS.key());
        boolean authors = sections.contains(DetailSection.AUTHORS.key());
        boolean tech = sections.contains(DetailSection.TECH.key());
        SnapshotData.ProjectState project = data.project(row.project);
        AssetSource.Images images = assets.images(project, row.name);
        Map<String, Object> c = new LinkedHashMap<String, Object>();
        c.put("name", id);
        c.put("project", row.project);
        c.put("title", row.title);
        c.put("description", row.description);
        c.put("group", row.group);
        c.put("category", multi ? row.project + " – " + row.category : row.category);
        c.put("categoryKey", row.categoryKey);
        c.put("subCategory", row.subCategory);
        c.put("resourceType", tech ? row.resourceType : "");
        c.put("superType", tech ? row.superType : "");
        c.put("isContainer", Boolean.valueOf(detail.container));
        c.put("hasDialog", Boolean.valueOf(row.hasDialog));
        c.put("dialogInherited", Boolean.valueOf(detail.dialogInherited));
        c.put("hasEditConfig", Boolean.valueOf(detail.hasEditConfig));
        c.put("hasDesignDialog", Boolean.valueOf(detail.hasDesignDialog));
        c.put("dialogFields", authors ? fields(detail) : new ArrayList<Object>());
        c.put("owner", row.owner);
        c.put("status", row.status);
        c.put("version", detail.version);
        c.put("tags", detail.tags);
        c.put("usageCount", Integer.valueOf(row.usageCount));
        c.put("createdAt", Long.valueOf(row.createdAt));
        c.put("updatedAt", Long.valueOf(row.updatedAt));
        c.put("qualityScore", Integer.valueOf(row.qualityScore));
        c.put("qualityGrade", row.qualityGrade);
        c.put("qualityMissing", detail.qualityMissing);
        if (row.documented) {
            c.put("readmePath", "README.md"); // the listing's "Documented" count; the README section itself is decided live
        }
        if (images.thumbnailPath != null) {
            c.put("thumbnailPath", images.thumbnailPath);
        }
        c.put("layoutCount", Integer.valueOf(images.layouts.size()));
        if (selected) {
            List<Object> layouts = new ArrayList<Object>();
            for (AssetSource.Layout l : images.layouts) {
                Map<String, Object> m = new LinkedHashMap<String, Object>();
                m.put("name", l.name);
                m.put("path", l.path);
                if (l.type != null) {
                    m.put("type", l.type);
                }
                if (l.unpublished) {
                    m.put("unpublished", Boolean.TRUE);
                }
                layouts.add(m);
            }
            c.put("layouts", layouts);
            List<Object> pages = new ArrayList<Object>();
            for (SnapshotData.PageUse p : business ? usage.of(row).pages : new ArrayList<SnapshotData.PageUse>()) {
                Map<String, Object> m = new LinkedHashMap<String, Object>();
                m.put("path", p.path);
                m.put("title", p.title);
                pages.add(m);
            }
            c.put("usages", pages);
            AssetSource.Readme readme = assets.readme(project, row.name);
            if (readme != null) {
                c.put("readmeText", readme.text);
                if (readme.unpublished) {
                    c.put("readmeUnpublished", Boolean.TRUE);
                }
            }
        }
        return c;
    }

    private static List<Object> fields(SnapshotData.Component detail) {
        List<Object> out = new ArrayList<Object>();
        Set<String> seen = new HashSet<String>();
        for (SnapshotData.Field f : detail.dialog) {
            if (!seen.add(f.name)) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("name", f.name);
            m.put("label", f.label);
            m.put("resourceType", f.type);
            m.put("required", Boolean.valueOf(f.required));
            out.add(m);
        }
        return out;
    }

    static long parseMillis(String iso) {
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (DateTimeParseException | NullPointerException e) {
            return 0L;
        }
    }
}
