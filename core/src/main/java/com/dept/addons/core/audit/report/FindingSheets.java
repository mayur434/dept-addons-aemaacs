package com.dept.addons.core.audit.report;

import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.component.Duplicate;
import com.dept.addons.core.audit.component.Duplicates;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.FragmentInfo;
import com.dept.addons.core.audit.result.PageInfo;
import com.dept.addons.core.audit.result.TemplateInfo;
import com.dept.addons.core.audit.result.UnresolvedTemplate;
import com.dept.addons.core.audit.result.UnresolvedType;
import com.dept.addons.core.audit.summary.BusinessSummary;
import com.dept.addons.core.audit.summary.Metric;
import com.dept.addons.core.audit.summary.Rules;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** The sheets that list what to act on: the duplicated components, and one row for each thing a metric counts as wrong. */
final class FindingSheets {

    static final String DUPLICATES = "Duplicates";
    static final String ISSUES = "Issues";

    static final String IDENTICAL = "Identical";
    static final String NEAR = "Near-identical (" + Rules.NEAR_SIMILARITY + "-99%)";
    static final String SIMILAR = "Similar (" + Duplicates.THRESHOLD + "-" + (Rules.NEAR_SIMILARITY - 1) + "%)";
    static final String LEGACY_ISSUE = "Retired AEM building blocks used in content";

    /** The metrics whose every counted thing is a row of the Issues sheet, in the order of the catalogue. */
    static final Metric[] LISTED = {Metric.NO_DIALOG, Metric.NO_GROUP, Metric.UNUSED_CUSTOM, Metric.TEMPLATES_UNUSED,
        Metric.STATIC_IN_USE, Metric.NO_TEMPLATE, Metric.FRAGMENTS_UNUSED, Metric.JSP, Metric.CLASSIC_DIALOGS,
        Metric.OVERLAYS, Metric.DEPRECATED, Metric.OLD_CORE, Metric.UNRESOLVED_TYPES, Metric.MISSING_TEMPLATES,
        Metric.DISABLED_WITH_PAGES, Metric.UNUSED_ALLOWED, Metric.DEEP_INHERITANCE};

    private final AuditData data;

    FindingSheets(AuditData data) {
        this.data = data;
    }

    /** One component of a set of copies, or one side of a pair that is not identical. */
    static final class Copy {
        int set;
        String match;
        /** The share of files in common, 0 to 100. */
        int alike;
        String resourceType;
        String site;
        int instances;
        int pages;
        boolean keep;
        /** The files the two components of a pair were compared on. */
        int files;
        List<String> differingFiles = Collections.emptyList();
    }

    /**
     * Identical copies as sets, each component once: identical is transitive, so pairs that share a component are one set.
     * Then every pair that is not identical, as a set of two.
     */
    List<Copy> copies() {
        Map<String, String> parent = new LinkedHashMap<String, String>();
        Map<String, String> sites = new HashMap<String, String>();
        List<Duplicate> others = new ArrayList<Duplicate>();
        // identical components hold the same files, so the number of one pair is that of every copy of the set
        Map<String, Integer> files = new HashMap<String, Integer>();
        for (Duplicate d : data.result.components.duplicates) {
            sites.put(d.componentA, d.siteA);
            sites.put(d.componentB, d.siteB);
            if (Rules.isIdentical(d)) {
                files.put(d.componentA, d.matchingFiles.size());
                files.put(d.componentB, d.matchingFiles.size());
                String a = root(parent, d.componentA);
                String b = root(parent, d.componentB);
                if (!a.equals(b)) {
                    parent.put(b, a);
                }
            } else {
                others.add(d);
            }
        }
        Map<String, List<Copy>> sets = new LinkedHashMap<String, List<Copy>>();
        for (String type : new ArrayList<String>(parent.keySet())) {
            String root = root(parent, type);
            List<Copy> set = sets.get(root);
            if (set == null) {
                set = new ArrayList<Copy>();
                sets.put(root, set);
            }
            Copy copy = copy(type, sites.get(type), IDENTICAL, 100);
            copy.files = files.get(type);
            set.add(copy);
        }
        List<List<Copy>> identical = new ArrayList<List<Copy>>(sets.values());
        for (List<Copy> set : identical) {
            // the most used copy first, which is the one to keep; the first by resource type when they are even
            Collections.sort(set, new Comparator<Copy>() {
                @Override
                public int compare(Copy a, Copy b) {
                    int order = Integer.compare(b.instances, a.instances);
                    return order != 0 ? order : a.resourceType.compareTo(b.resourceType);
                }
            });
            set.get(0).keep = true;
        }
        // the largest sets first
        Collections.sort(identical, new Comparator<List<Copy>>() {
            @Override
            public int compare(List<Copy> a, List<Copy> b) {
                int order = Integer.compare(b.size(), a.size());
                return order != 0 ? order : a.get(0).resourceType.compareTo(b.get(0).resourceType);
            }
        });
        Collections.sort(others, new Comparator<Duplicate>() {
            @Override
            public int compare(Duplicate a, Duplicate b) {
                int order = Integer.compare(b.similarity, a.similarity);
                if (order == 0) {
                    order = a.componentA.compareTo(b.componentA);
                }
                return order != 0 ? order : a.componentB.compareTo(b.componentB);
            }
        });
        List<Copy> rows = new ArrayList<Copy>();
        int number = 0;
        for (List<Copy> set : identical) {
            number++;
            for (Copy copy : set) {
                copy.set = number;
                rows.add(copy);
            }
        }
        for (Duplicate d : others) {
            number++;
            String match = Rules.isNearIdentical(d) ? NEAR : SIMILAR;
            Copy a = copy(d.componentA, d.siteA, match, d.similarity);
            Copy b = copy(d.componentB, d.siteB, match, d.similarity);
            Copy keep = a.instances >= b.instances ? a : b;
            keep.keep = true;
            for (Copy copy : new Copy[] {keep, keep == a ? b : a}) {
                copy.set = number;
                copy.files = d.matchingFiles.size() + d.differingFiles.size();
                copy.differingFiles = d.differingFiles;
                rows.add(copy);
            }
        }
        return rows;
    }

    private static String root(Map<String, String> parent, String type) {
        if (!parent.containsKey(type)) {
            parent.put(type, type);
        }
        String at = type;
        while (!parent.get(at).equals(at)) {
            // shortens the path on the way
            parent.put(at, parent.get(parent.get(at)));
            at = parent.get(at);
        }
        return at;
    }

    private Copy copy(String type, String site, String match, int alike) {
        Copy copy = new Copy();
        copy.resourceType = type;
        copy.site = site;
        copy.match = match;
        copy.alike = alike;
        ComponentUsage u = data.usageByType.get(type);
        copy.instances = u == null ? 0 : u.instances;
        copy.pages = Rules.pagesOf(u);
        return copy;
    }

    private String suggestion(Copy copy) {
        if (!IDENTICAL.equals(copy.match)) {
            return SIMILAR.equals(copy.match) ? "Review both" : copy.keep ? "Keep" : "Merge into the kept one";
        }
        return copy.keep ? "Keep" : "Replace with the kept one";
    }

    TableSheet<Copy> duplicates() {
        List<Copy> rows = copies();
        BusinessSummary.Duplication figures = data.summary.duplication;
        int sets = 0;
        for (Copy copy : rows) {
            sets = IDENTICAL.equals(copy.match) ? Math.max(sets, copy.set) : sets;
        }
        String subtitle = "Identical: " + Labels.count(figures.identicalComponents, "component") + " in "
                + Labels.count(sets, "set") + " (" + Labels.count(figures.identicalPairs, "pair") + "). Near-identical: "
                + Labels.count(figures.nearPairs, "pair") + " (" + Labels.count(figures.nearComponents, "component")
                + "). Similar: " + Labels.count(figures.similarPairs, "pair") + " ("
                + Labels.count(figures.similarComponents, "component") + ").";
        TableSheet<Copy> sheet = new TableSheet<Copy>(DUPLICATES, subtitle,
                "No components with " + Duplicates.THRESHOLD + "% or more of their files in common were found.", rows);
        sheet.note = "A set of identical copies lists every copy once; the other sets are pairs. Site names, titles and "
                + "groups are ignored when files are compared; a match that rests on very few files says little. "
                + (data.usage ? "The most used copy is suggested to keep (the first by resource type when even)."
                        : "Usage was not read, so the copy to keep is only a starting point.")
                + (data.result.componentFilter.isEmpty() && data.result.componentGroupFilter.isEmpty() ? ""
                        : " A copy of a chosen component is listed even when it was not chosen itself.");
        sheet.column("Set", c -> c.set).centred();
        sheet.column("Match", c -> c.match).max(24)
                .look(c -> IDENTICAL.equals(c.match) ? Look.RED : NEAR.equals(c.match) ? Look.AMBER : Look.NEUTRAL);
        sheet.column("Files in common", c -> new Cell.Percent(c.alike));
        sheet.column("Files compared", c -> c.files);
        sheet.column("Component", c -> data.componentName(c.resourceType)).max(34).look(c -> Look.STRONG);
        sheet.column("Project", c -> c.site).max(26);
        if (data.usage) {
            sheet.column("Instances", c -> c.instances);
            sheet.column("Pages", c -> c.pages);
        }
        sheet.column("Suggestion", c -> suggestion(c)).max(28)
                .look(c -> c.keep && !SIMILAR.equals(c.match) ? Look.STRONG : null);
        sheet.column("Files that differ", c -> DetailSheets.named(c.differingFiles)).max(40);
        sheet.column("Resource type", c -> c.resourceType).max(60);
        return sheet;
    }

    /** One thing to act on. */
    static final class Issue {
        String status;
        String area;
        String issue;
        String item;
        String project;
        Integer pages;
        String where;
        int rank;
    }

    TableSheet<Issue> issues() {
        final List<Issue> rows = new ArrayList<Issue>();
        for (Metric metric : LISTED) {
            BusinessSummary.Value value = value(metric);
            // a metric the summary left out was not judged, so nothing is listed for it either
            if (value != null) {
                list(rows, metric, value);
            }
        }
        if (Rules.looksForMissingTypes(data.result)) {
            for (UnresolvedType type : data.result.unresolvedTypes) {
                if (UnresolvedType.LEGACY.equals(type.kind)) {
                    Issue issue = issue(BusinessSummary.NONE, Metric.Area.CLOUD.getLabel(), LEGACY_ISSUE,
                            AuditData.last(type.resourceType), "", type.resourceType);
                    issue.pages = Integer.valueOf(type.pageCount);
                    rows.add(issue);
                }
            }
        }
        // red first, then amber, then the rest, each in the order of the metrics
        Collections.sort(rows, new Comparator<Issue>() {
            @Override
            public int compare(Issue a, Issue b) {
                return Integer.compare(a.rank, b.rank);
            }
        });
        int red = 0;
        int amber = 0;
        for (Issue issue : rows) {
            red += BusinessSummary.RED.equals(issue.status) ? 1 : 0;
            amber += BusinessSummary.AMBER.equals(issue.status) ? 1 : 0;
        }
        String subtitle = Labels.count(rows.size(), "row") + ": " + Labels.count(red, "red", "red") + ", "
                + Labels.count(amber, "amber", "amber") + ", " + Labels.count(rows.size() - red - amber, "for information",
                        "for information") + ". One component, page, template or reference can appear under several issues.";
        TableSheet<Issue> sheet = new TableSheet<Issue>(ISSUES, subtitle, "Nothing to list: no measure found a problem.", rows);
        sheet.note = "Filter by Issue to work through one kind. What to do about each is on the Metrics sheet."
                + (Rules.looksForMissingTypes(data.result)
                        ? " For missing and retired building blocks, pages affected includes Experience Fragments." : "");
        sheet.column("Rating", i -> Labels.rating(i.status)).max(16).look(i -> Labels.look(i.status));
        sheet.column("Area", i -> i.area).max(24);
        sheet.column("Issue", i -> i.issue).max(44);
        sheet.column("Item", i -> i.item).max(36).look(i -> Look.STRONG);
        sheet.column("Project or site", i -> i.project).max(26);
        sheet.column("Pages affected", i -> i.pages);
        sheet.column("Path or resource type", i -> i.where).max(76);
        return sheet;
    }

    private BusinessSummary.Value value(Metric metric) {
        for (BusinessSummary.Value value : data.summary.metrics) {
            if (value.id.equals(metric.getId())) {
                return value;
            }
        }
        return null;
    }

    private static Issue issue(String status, String area, String what, String item, String project, String where) {
        Issue issue = new Issue();
        issue.status = status;
        issue.area = area;
        issue.issue = what;
        issue.item = item;
        issue.project = project;
        issue.where = where;
        issue.rank = BusinessSummary.RED.equals(status) ? 0 : BusinessSummary.AMBER.equals(status) ? 1 : 2;
        return issue;
    }

    private void list(List<Issue> rows, Metric metric, BusinessSummary.Value value) {
        // a measure that is fine has things it counts only when its benchmark allows some
        String status = value.status;
        switch (metric) {
            case NO_DIALOG:
                components(rows, metric, status, Rules::isWithoutDialog);
                break;
            case NO_GROUP:
                components(rows, metric, status, Rules::isWithoutGroup);
                break;
            case UNUSED_CUSTOM:
                components(rows, metric, status, c -> Rules.isUnusedCustom(c, data.usageByType.get(c.resourceType)));
                break;
            case UNUSED_ALLOWED:
                components(rows, metric, status, c -> Rules.isUnusedButOffered(c, data.usageByType.get(c.resourceType)));
                break;
            case JSP:
                components(rows, metric, status, Rules::isJspOnly);
                break;
            case CLASSIC_DIALOGS:
                components(rows, metric, status, c -> c.hasClassicDialog);
                break;
            case OVERLAYS:
                components(rows, metric, status,
                        c -> Rules.is(c, com.dept.addons.core.audit.component.Classification.OOTB));
                break;
            case DEPRECATED:
                components(rows, metric, status, Rules::isDeprecated);
                break;
            case OLD_CORE:
                components(rows, metric, status, Rules::isOnOldCore);
                break;
            case DEEP_INHERITANCE:
                components(rows, metric, status, Rules::isDeeplyInherited);
                break;
            case TEMPLATES_UNUSED:
                templates(rows, metric, status, Rules::isUnused);
                break;
            case STATIC_IN_USE:
                templates(rows, metric, status, Rules::isStaticInUse);
                break;
            case DISABLED_WITH_PAGES:
                templates(rows, metric, status, Rules::isNotReleasedInUse);
                break;
            case NO_TEMPLATE:
                for (PageInfo page : data.result.pages) {
                    if (page.template.isEmpty()) {
                        Issue issue = issue(status, metric, AuditData.name(page), page.site, page.path);
                        issue.pages = Integer.valueOf(1);
                        rows.add(issue);
                    }
                }
                break;
            case MISSING_TEMPLATES:
                for (UnresolvedTemplate template : data.result.unresolvedTemplates) {
                    Issue issue = issue(status, metric, AuditData.last(template.path), AuditData.project(template.path),
                            template.path);
                    issue.pages = Integer.valueOf(template.pageCount);
                    rows.add(issue);
                }
                break;
            case FRAGMENTS_UNUSED:
                for (FragmentInfo fragment : data.result.fragments) {
                    if (Rules.isUnused(fragment)) {
                        rows.add(issue(status, metric, AuditData.name(fragment), fragment.site, fragment.path));
                    }
                }
                break;
            case UNRESOLVED_TYPES:
                for (UnresolvedType type : data.result.unresolvedTypes) {
                    if (UnresolvedType.UNRESOLVED.equals(type.kind)) {
                        // the folder below /apps the missing type would live in
                        String project = type.resourceType.substring(0, Math.max(0, type.resourceType.indexOf('/')));
                        Issue issue = issue(status, metric, AuditData.last(type.resourceType), project, type.resourceType);
                        issue.pages = Integer.valueOf(type.pageCount);
                        rows.add(issue);
                    }
                }
                break;
            default:
                throw new IllegalStateException("No rows are defined for " + metric.getId());
        }
    }

    private static Issue issue(String status, Metric metric, String item, String project, String where) {
        return issue(status, metric.getArea().getLabel(), metric.getLabel(), item, project, where);
    }

    private void components(List<Issue> rows, Metric metric, String status, Predicate<ComponentInfo> counted) {
        for (ComponentInfo c : data.sorted) {
            if (counted.test(c)) {
                Issue issue = issue(status, metric, AuditData.name(c), c.site, c.resourceType);
                if (data.usage) {
                    issue.pages = Integer.valueOf(Rules.pagesOf(data.usageByType.get(c.resourceType)));
                }
                rows.add(issue);
            }
        }
    }

    private void templates(List<Issue> rows, Metric metric, String status, Predicate<TemplateInfo> counted) {
        for (TemplateInfo t : data.result.templates) {
            if (counted.test(t)) {
                Issue issue = issue(status, metric, AuditData.name(t), AuditData.project(t.path), t.path);
                issue.pages = Integer.valueOf(Rules.pagesOf(t));
                rows.add(issue);
            }
        }
    }
}
