package com.dept.addons.core.audit.report;

import com.dept.addons.core.audit.component.Classification;
import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.component.ComponentTypes;
import com.dept.addons.core.audit.component.CrossSiteEntry;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.FragmentInfo;
import com.dept.addons.core.audit.result.PageInfo;
import com.dept.addons.core.audit.result.PublishStatus;
import com.dept.addons.core.audit.result.TemplateInfo;
import com.dept.addons.core.audit.result.UnresolvedTemplate;
import com.dept.addons.core.audit.result.UnresolvedType;
import com.dept.addons.core.audit.summary.ComponentQuality;
import com.dept.addons.core.audit.summary.Dates;
import com.dept.addons.core.audit.summary.Rules;
import java.time.Instant;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** The sheets that list what was audited: one row for each component, place of use, page, template and fragment. */
final class DetailSheets {

    static final String COMPONENTS = "Components";
    static final String USAGE = "Component usage";
    static final String PAGES = "Pages";
    static final String TEMPLATES = "Templates";
    static final String FRAGMENTS = "Experience Fragments";

    static final String USED = "Used";
    static final String USED_THROUGH = "Used through child components";
    static final String UNUSED = "Unused";
    static final String NOT_SEEN = "Not on the pages read";

    /** The most names one cell lists; the rest are counted in words. */
    static final int MOST_NAMED = 20;

    private static final String PAGE = "Page";
    private static final String TEMPLATE = "Template";
    private static final String FRAGMENT = "Experience Fragment";

    private final AuditData data;

    DetailSheets(AuditData data) {
        this.data = data;
    }

    /** Names joined for one cell; what does not fit is said, never silently dropped. */
    static String named(List<String> names) {
        return named(names, ", ");
    }

    private static String named(List<String> names, String between) {
        if (names.size() <= MOST_NAMED) {
            return String.join(between, names);
        }
        return String.join(between, names.subList(0, MOST_NAMED)) + " and " + (names.size() - MOST_NAMED) + " more";
    }

    /** A stored moment as a date cell; text that is no moment stays text. */
    private static Object moment(String iso) {
        Instant moment = Dates.parse(iso);
        return moment == null ? iso : moment;
    }

    String usageWord(ComponentUsage u) {
        String status = Rules.usageStatus(u);
        if (ComponentUsage.USED.equals(status)) {
            return USED;
        }
        if (ComponentUsage.INDIRECT.equals(status)) {
            return USED_THROUGH;
        }
        return data.judgesUnused ? UNUSED : NOT_SEEN;
    }

    private static String dialog(ComponentInfo c) {
        if (c.hasDialog) {
            return "Own";
        }
        if (c.dialogInherited) {
            return "Inherited";
        }
        return c.hasClassicDialog ? "Classic only" : "None";
    }

    private static String cloudConcerns(ComponentInfo c) {
        List<String> concerns = new ArrayList<String>();
        if (Rules.isJspOnly(c)) {
            concerns.add("JSP without HTL");
        }
        if (c.hasClassicDialog) {
            concerns.add("Classic dialog");
        }
        if (Rules.is(c, Classification.OOTB)) {
            concerns.add("Overlay");
        }
        if (Rules.isDeprecated(c)) {
            concerns.add("Deprecated base");
        }
        if (Rules.isOnOldCore(c)) {
            // the hint without its closing advice in brackets
            int advice = c.coreVersionHint.indexOf(" (");
            concerns.add(advice < 0 ? c.coreVersionHint : c.coreVersionHint.substring(0, advice));
        }
        return String.join("; ", concerns);
    }

    /** Component name and project to what is known about the same name in other projects. */
    private Map<String, String> sharedNames() {
        Map<String, String> shared = new HashMap<String, String>();
        for (CrossSiteEntry entry : data.result.components.crossSiteReuse) {
            if (entry.sites.size() > 1) {
                String words = "In " + entry.sites.size() + " projects, "
                        + (entry.identical ? "identical code" : "code differs");
                for (String site : entry.sites) {
                    shared.put(site + " " + entry.leafName, words);
                }
            }
        }
        return shared;
    }

    TableSheet<ComponentInfo> components() {
        Set<String> projects = new HashSet<String>();
        int unused = 0;
        for (ComponentInfo c : data.sorted) {
            projects.add(c.site);
            unused += data.usage && ComponentUsage.UNUSED.equals(Rules.usageStatus(data.usageByType.get(c.resourceType)))
                    ? 1 : 0;
        }
        String subtitle = Labels.count(data.sorted.size(), "component") + " in " + Labels.count(projects.size(), "project");
        if (data.usage) {
            subtitle += data.judgesUnused ? ", " + String.format(java.util.Locale.ROOT, "%,d", unused) + " unused." : ".";
            subtitle += " Pages count every page read; instances also count those in "
                    + (data.fragments ? "Experience Fragments and " : "") + "templates.";
        } else {
            subtitle += ".";
        }
        TableSheet<ComponentInfo> sheet = new TableSheet<ComponentInfo>(COMPONENTS, subtitle, "No components were found.",
                data.sorted);
        sheet.column("Component", c -> AuditData.name(c)).max(34).look(c -> Look.STRONG);
        sheet.column("Project", c -> c.site).max(26);
        sheet.column("Group", c -> c.group.trim().isEmpty() ? "No group" : c.group).max(30);
        sheet.column("Type", c -> Labels.classification(c.classification)).max(22);
        if (data.usage) {
            sheet.column("Usage", c -> usageWord(data.usageByType.get(c.resourceType))).max(18)
                    .look(c -> UNUSED.equals(usageWord(data.usageByType.get(c.resourceType))) ? Look.AMBER : null);
            sheet.column("Pages", c -> Rules.pagesOf(data.usageByType.get(c.resourceType)));
            sheet.column("Live pages", c -> usageOf(c).livePages);
            sheet.column("Instances", c -> usageOf(c).instances);
            if (data.templates) {
                sheet.column("In templates", c -> usageOf(c).templates.size());
            }
            if (data.fragments) {
                sheet.column("In fragments", c -> usageOf(c).experienceFragments.size());
            }
            if (data.templates) {
                sheet.column("Allowed by a policy", c -> Labels.yesNo(usageOf(c).policyAllowed)).centred();
            }
        }
        sheet.column("Dialog", c -> dialog(c)).max(14);
        sheet.column("Quality (0-100)", c -> ComponentQuality.score(c));
        sheet.column("Missing for full quality", c -> String.join(", ", ComponentQuality.missing(c))).max(30);
        sheet.column("Cloud readiness concerns", c -> cloudConcerns(c)).max(30);
        if (data.result.components.duplicatesChecked) {
            Map<String, String> shared = sharedNames();
            sheet.column("Same name elsewhere", c -> shared.get(c.site + " " + c.baseName)).max(32);
        }
        sheet.column("Built on (super type)", c -> c.superType).max(66);
        sheet.column("Resource type", c -> c.resourceType).max(72);
        return sheet;
    }

    private ComponentUsage usageOf(ComponentInfo c) {
        ComponentUsage u = data.usageByType.get(c.resourceType);
        return u == null ? new ComponentUsage() : u;
    }

    /** One place a resource type is used. */
    static final class Location {
        final String resourceType;
        final String kind;
        final String path;

        private Location(String resourceType, String kind, String path) {
            this.resourceType = resourceType;
            this.kind = kind;
            this.path = path;
        }
    }

    /**
     * Every place of every resource type, in the order they are added. A row is made when it is asked for and not kept:
     * there can be one for every pair of a page and a component.
     */
    private static final class Locations extends AbstractList<Location> {
        private final List<String> types = new ArrayList<String>();
        private final List<String> kinds = new ArrayList<String>();
        private final List<List<String>> paths = new ArrayList<List<String>>();
        /** The first row of each list of paths. */
        private final NavigableMap<Integer, Integer> starts = new TreeMap<Integer, Integer>();
        private int size;

        /** @param kind what the paths are, or null when each path says it itself */
        private void add(String type, String kind, List<String> places) {
            if (!places.isEmpty()) {
                starts.put(size, paths.size());
                types.add(type);
                kinds.add(kind);
                paths.add(places);
                size += places.size();
            }
        }

        @Override
        public Location get(int row) {
            if (row < 0 || row >= size) {
                throw new IndexOutOfBoundsException(String.valueOf(row));
            }
            Map.Entry<Integer, Integer> start = starts.floorEntry(row);
            int list = start.getValue();
            String path = paths.get(list).get(row - start.getKey());
            String kind = kinds.get(list);
            if (kind == null) {
                kind = path.startsWith("/content/experience-fragments/") ? FRAGMENT : PAGE;
            }
            return new Location(types.get(list), kind, path);
        }

        @Override
        public int size() {
            return size;
        }
    }

    TableSheet<Location> usage() {
        Map<String, Object> records = new TreeMap<String, Object>();
        for (ComponentUsage u : data.result.usage) {
            records.put(u.resourceType, u);
        }
        Map<String, UnresolvedType> unresolved = new HashMap<String, UnresolvedType>();
        for (UnresolvedType type : data.result.unresolvedTypes) {
            unresolved.put(type.resourceType, type);
            if (!records.containsKey(type.resourceType)) {
                records.put(type.resourceType, type);
            }
        }
        Locations rows = new Locations();
        for (Map.Entry<String, Object> record : records.entrySet()) {
            if (record.getValue() instanceof ComponentUsage) {
                ComponentUsage u = (ComponentUsage) record.getValue();
                rows.add(record.getKey(), PAGE, u.pages);
                rows.add(record.getKey(), TEMPLATE, u.templates);
                rows.add(record.getKey(), FRAGMENT, u.experienceFragments);
            } else {
                rows.add(record.getKey(), null, ((UnresolvedType) record.getValue()).pages);
            }
        }
        String subtitle = Labels.count(rows.size(), "place") + " of use: one row for each component and each page"
                + (data.templates ? ", template" : "") + (data.fragments ? " or Experience Fragment" : "")
                + " that holds it. Filter by component to see where it is used.";
        if (!data.allPages()) {
            subtitle += " Pages listed: " + Labels.pageStatus(data.result.pageStatus).toLowerCase(java.util.Locale.ROOT)
                    + " (page status filter).";
        }
        TableSheet<Location> sheet = new TableSheet<Location>(USAGE, subtitle,
                "No component was found in the content that was read.", rows);
        sheet.column("Component", l -> data.componentName(l.resourceType)).max(34).look(l -> Look.STRONG);
        sheet.column("Belongs to", l -> owner(l.resourceType, unresolved)).max(26)
                .look(l -> isMissing(l.resourceType, unresolved) ? Look.RED : null);
        sheet.column("Used on", l -> l.kind).max(20);
        sheet.column("Title", l -> title(l)).max(38);
        sheet.column("Site", l -> TEMPLATE.equals(l.kind) ? "" : AuditData.project(l.path)).max(26);
        sheet.column("Page status", l -> {
            PageInfo page = PAGE.equals(l.kind) ? data.pageByPath.get(l.path) : null;
            return page == null ? "" : Labels.published(page.status);
        }).max(30);
        sheet.column("Instances on page", l -> {
            PageInfo page = PAGE.equals(l.kind) ? data.pageByPath.get(l.path) : null;
            return page == null ? null : page.components.get(l.resourceType);
        });
        sheet.column("Path", l -> l.path).max(76);
        sheet.column("Resource type", l -> l.resourceType).max(72);
        return sheet;
    }

    private static boolean isMissing(String resourceType, Map<String, UnresolvedType> unresolved) {
        UnresolvedType type = unresolved.get(resourceType);
        return type != null && UnresolvedType.UNRESOLVED.equals(type.kind);
    }

    private String owner(String resourceType, Map<String, UnresolvedType> unresolved) {
        ComponentInfo c = data.componentByType.get(resourceType);
        if (c != null) {
            return c.site;
        }
        if (isMissing(resourceType, unresolved)) {
            return "Missing: not defined";
        }
        return ComponentTypes.isLegacy(resourceType) ? "AEM (deprecated)" : "AEM or another library";
    }

    private String title(Location location) {
        if (TEMPLATE.equals(location.kind)) {
            return data.templateName(location.path);
        }
        if (FRAGMENT.equals(location.kind)) {
            return data.fragmentName(location.path);
        }
        PageInfo page = data.pageByPath.get(location.path);
        return page == null ? AuditData.last(location.path) : AuditData.name(page);
    }

    TableSheet<PageInfo> pages() {
        List<PageInfo> pages = data.result.pages;
        int live = 0;
        for (PageInfo page : pages) {
            live += PublishStatus.isLive(page.status) ? 1 : 0;
        }
        String subtitle;
        if (data.allPages()) {
            subtitle = Labels.count(pages.size(), "page") + " in the selected folders: "
                    + String.format(java.util.Locale.ROOT, "%,d", live) + " live, "
                    + String.format(java.util.Locale.ROOT, "%,d", pages.size() - live) + " not live.";
        } else {
            subtitle = Labels.pageStatus(data.result.pageStatus) + " (page status filter): "
                    + Labels.count(pages.size(), "page") + " listed.";
        }
        TableSheet<PageInfo> sheet = new TableSheet<PageInfo>(PAGES, subtitle,
                "No pages were found in the selected folders.", pages);
        sheet.column("Page", p -> AuditData.name(p)).max(38).look(p -> Look.STRONG);
        sheet.column("Site", p -> p.site).max(26);
        sheet.column("Language", p -> p.language).centred();
        sheet.column("Status", p -> Labels.published(p.status)).max(30);
        sheet.column("Template", p -> p.template.isEmpty() ? "No template" : data.templateName(p.template)).max(30)
                .look(p -> p.template.isEmpty() ? Look.AMBER : null);
        sheet.column("Last modified (UTC)", p -> moment(p.lastModified)).max(20);
        if (data.usage) {
            sheet.column("Component instances", p -> p.componentCount);
            sheet.column("Different components", p -> p.components.size());
            sheet.column("Missing components", p -> {
                List<String> names = new ArrayList<String>();
                for (String type : p.unresolvedComponents) {
                    names.add(AuditData.last(type));
                }
                return named(names);
            }).max(28).look(p -> p.unresolvedComponents.isEmpty() ? null : Look.RED);
        }
        if (data.fragments) {
            sheet.column("Experience Fragments used", p -> {
                List<String> names = new ArrayList<String>();
                for (String path : p.experienceFragments) {
                    names.add(data.fragmentName(path));
                }
                return named(names);
            }).max(30);
        }
        sheet.column("Live copy", p -> Labels.yesNo(p.liveCopy)).centred();
        sheet.column("Path", p -> p.path).max(70);
        sheet.column("Template path", p -> p.template).max(56);
        return sheet;
    }

    TableSheet<TemplateInfo> templates() {
        int unused = 0;
        for (TemplateInfo template : data.result.templates) {
            unused += Rules.isUnused(template) ? 1 : 0;
        }
        String subtitle = Labels.count(data.result.templates.size(), "template") + ", "
                + String.format(java.util.Locale.ROOT, "%,d", unused)
                + (data.judgesUnused ? " unused (no pages and no fragment variations)." : " without pages or fragment variations among "
                        + "those read.") + " Pages count every page read.";
        TableSheet<TemplateInfo> sheet = new TableSheet<TemplateInfo>(TEMPLATES, subtitle, "No templates were found.",
                data.result.templates);
        sheet.note = reconciliation();
        sheet.column("Template", t -> AuditData.name(t)).max(34).look(t -> Look.STRONG);
        sheet.column("Project", t -> AuditData.project(t.path)).max(26);
        sheet.column("Kind", t -> Labels.templateKind(t.kind)).max(14)
                .look(t -> Rules.isStaticInUse(t) ? Look.RED : null);
        sheet.column("Status", t -> Labels.templateStatus(t.status)).max(14)
                .look(t -> Rules.isNotReleasedInUse(t) ? Look.RED : null);
        // without the fragments read, a template without pages may still be used by them: say only what was seen
        String nothing = data.result.fragmentsRead ? UNUSED : "No pages";
        sheet.column("Usage", t -> !Rules.isUnused(t) ? USED : data.judgesUnused ? nothing : NOT_SEEN).max(14)
                .look(t -> Rules.isUnused(t) && data.judgesUnused ? Look.AMBER : null);
        sheet.column("Pages", t -> Rules.pagesOf(t));
        if (data.result.fragmentsRead) {
            sheet.column("Fragment variations", t -> t.fragmentVariations);
        }
        sheet.column("Live pages", t -> t.livePages);
        sheet.column("Pages not live", t -> t.notLivePages);
        sheet.column("Components in template", t -> {
            Set<String> types = new HashSet<String>(t.structureComponents);
            types.addAll(t.initialComponents);
            return types.size();
        });
        sheet.column("Policies", t -> t.policies.size());
        sheet.column("Components allowed by name", t -> t.allowedComponents.size());
        sheet.column("Allowed component groups", t -> named(t.allowedGroups, "\n")).max(62);
        if (data.fragments) {
            sheet.column("Experience Fragments in template", t -> t.experienceFragments.size());
        }
        sheet.column("Path", t -> t.path).max(70);
        return sheet;
    }

    /** Adds up the pages by the templates they name, so that the total can be checked; only for an unfiltered run. */
    private String reconciliation() {
        if (!data.allPages() || !data.result.templateFilter.isEmpty()) {
            return "";
        }
        long listed = 0;
        for (TemplateInfo t : data.result.templates) {
            listed += Rules.pagesOf(t);
        }
        Set<String> missing = new HashSet<String>();
        for (UnresolvedTemplate t : data.result.unresolvedTemplates) {
            missing.add(t.path);
        }
        long unresolved = 0;
        long none = 0;
        long other = 0;
        for (PageInfo page : data.result.pages) {
            if (page.template.isEmpty()) {
                none++;
            } else if (missing.contains(page.template)) {
                unresolved++;
            } else if (!data.templateByPath.containsKey(page.template)) {
                other++;
            }
        }
        // a template outside the selected projects leaves pages on templates that are not listed
        String rest = other > 0 ? " + " + other + " on other templates not listed" : "";
        return "Pages by template: " + listed + " on the templates below + " + unresolved + " on missing templates (see Issues) + "
                + none + " with no template" + rest + " = " + (listed + unresolved + none + other) + " of "
                + data.result.pages.size() + " pages.";
    }

    TableSheet<FragmentInfo> fragments() {
        int unused = 0;
        for (FragmentInfo fragment : data.result.fragments) {
            unused += Rules.isUnused(fragment) ? 1 : 0;
        }
        String subtitle = Labels.count(data.result.fragments.size(), "Experience Fragment") + ", "
                + String.format(java.util.Locale.ROOT, "%,d", unused)
                + (data.judgesUnused ? " unused" : " not included by anything read")
                + ". Used means a page, a template or another fragment includes it.";
        TableSheet<FragmentInfo> sheet = new TableSheet<FragmentInfo>(FRAGMENTS, subtitle,
                "No Experience Fragments were found.", data.result.fragments);
        sheet.column("Experience Fragment", f -> AuditData.name(f)).max(34).look(f -> Look.STRONG);
        sheet.column("Site", f -> f.site).max(26);
        sheet.column("Usage", f -> !Rules.isUnused(f) ? USED : data.judgesUnused ? UNUSED : NOT_SEEN).max(18)
                .look(f -> Rules.isUnused(f) && data.judgesUnused ? Look.AMBER : null);
        if (data.pages) {
            sheet.column("Pages", f -> Rules.pagesOf(f));
            sheet.column("Live pages", f -> f.usedOnLivePages);
        }
        sheet.column("Templates", f -> f.usedInTemplates.size());
        sheet.column("Other fragments", f -> f.usedInFragments.size());
        sheet.column("Variations", f -> f.variants.size());
        sheet.column("Live variations", f -> {
            int live = 0;
            for (String status : f.variants.values()) {
                live += PublishStatus.isLive(status) ? 1 : 0;
            }
            return live;
        });
        sheet.column("Different components", f -> f.components.size());
        sheet.column("Included by", f -> includedBy(f)).max(40);
        sheet.column("Last modified (UTC)", f -> moment(f.lastModified)).max(20);
        sheet.column("Path", f -> f.path).max(70);
        return sheet;
    }

    /** The names of the templates and fragments that include a fragment; its pages are on the Pages sheet. */
    private String includedBy(FragmentInfo fragment) {
        Set<String> names = new LinkedHashSet<String>();
        for (String path : fragment.usedInTemplates) {
            names.add("Template: " + data.templateName(path));
        }
        for (String path : fragment.usedInFragments) {
            names.add("Fragment: " + data.fragmentName(path));
        }
        return named(new ArrayList<String>(names));
    }
}
