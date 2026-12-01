package com.dept.addons.core.audit.summary;

import com.dept.addons.core.audit.component.Classification;
import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.FragmentInfo;
import com.dept.addons.core.audit.result.PageInfo;
import com.dept.addons.core.audit.result.PublishStatus;
import com.dept.addons.core.audit.result.TemplateInfo;
import com.dept.addons.core.audit.result.UnresolvedTemplate;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The headline metrics per site (the first folder below {@code /content}). For a site a metric counts what the pages of
 * that site use: the project components on them, the templates they were made from, and the site's own Experience
 * Fragments.
 */
final class SiteMatrix {

    /** What the pages of one site use. */
    private static final class Site {
        private int pages;
        private int livePages;
        private final Set<String> components = new TreeSet<String>();
        private final Set<String> templates = new HashSet<String>();
        private final Set<String> missingTypes = new HashSet<String>();
        private int withoutTemplate;
        private int fragments;
        private int unusedFragments;
    }

    private SiteMatrix() {
    }

    static void fill(BusinessSummary summary, AuditResult result) {
        boolean components = Rules.componentsRead(result) && result.usageRead;
        columns(summary, components, result);

        Map<String, ComponentInfo> byType = new HashMap<String, ComponentInfo>();
        if (components) {
            for (ComponentInfo c : result.components.components) {
                byType.put(c.resourceType, c);
            }
        }
        Map<String, Site> sites = new TreeMap<String, Site>();
        // a run about Experience Fragments only may name some pages, which are not the pages of a site
        List<PageInfo> pages = result.usageRead || result.templatesRead ? result.pages : Collections.<PageInfo>emptyList();
        for (PageInfo page : pages) {
            Site site = site(sites, page.site);
            site.pages++;
            site.livePages += PublishStatus.isLive(page.status) ? 1 : 0;
            for (String type : page.components.keySet()) {
                if (byType.containsKey(type)) {
                    site.components.add(type);
                }
            }
            if (page.template.isEmpty()) {
                site.withoutTemplate++;
            } else {
                site.templates.add(page.template);
            }
            site.missingTypes.addAll(page.unresolvedComponents);
        }
        if (result.fragmentsRead) {
            for (FragmentInfo fragment : result.fragments) {
                Site site = site(sites, fragment.site);
                site.fragments++;
                site.unusedFragments += Rules.isUnused(fragment) ? 1 : 0;
            }
        }
        if (summary.siteMetrics.isEmpty()) {
            return;
        }

        Map<String, TemplateInfo> templates = new HashMap<String, TemplateInfo>();
        for (TemplateInfo t : result.templates) {
            templates.put(t.path, t);
        }
        Set<String> missingTemplates = new HashSet<String>();
        for (UnresolvedTemplate t : result.unresolvedTemplates) {
            missingTemplates.add(t.path);
        }
        for (Map.Entry<String, Site> entry : sites.entrySet()) {
            BusinessSummary.SiteRow row = new BusinessSummary.SiteRow();
            row.site = BusinessNames.of(entry.getKey());
            row.pages = entry.getValue().pages;
            row.livePages = entry.getValue().livePages;
            Map<Metric, Double> values = values(entry.getValue(), byType, templates, missingTemplates);
            for (String id : summary.siteMetrics) {
                Double value = values.get(Metric.fromId(id));
                if (value != null) {
                    row.values.put(id, value);
                }
            }
            summary.sites.add(row);
        }
    }

    private static void columns(BusinessSummary summary, boolean components, AuditResult result) {
        Map<Metric, String> columns = new LinkedHashMap<Metric, String>();
        if (components) {
            columns.put(Metric.COMPONENTS_TOTAL, "Components used");
            columns.put(Metric.CUSTOM_SHARE, "Custom, of the components used");
            columns.put(Metric.QUALITY, "Average quality of the components used");
        }
        if (result.templatesRead) {
            columns.put(Metric.TEMPLATES_TOTAL, "Templates used");
            columns.put(Metric.STATIC_IN_USE, "Old static templates used");
        }
        if (result.templatesRead && result.templateFilter.isEmpty()) {
            columns.put(Metric.NO_TEMPLATE, "Pages without a template");
        }
        if (Rules.looksForMissingTypes(result)) {
            columns.put(Metric.UNRESOLVED_TYPES, "Missing components on pages");
        }
        if (result.templatesRead) {
            columns.put(Metric.MISSING_TEMPLATES, "Missing templates used");
            columns.put(Metric.DISABLED_WITH_PAGES, "Draft or disabled templates used");
        }
        if (result.fragmentsRead) {
            columns.put(Metric.FRAGMENTS_TOTAL, "Experience Fragments");
            if (Rules.judgesUnused(result)) {
                columns.put(Metric.FRAGMENTS_UNUSED, "Unused Experience Fragments");
            }
        }
        for (Map.Entry<Metric, String> column : columns.entrySet()) {
            summary.siteMetrics.add(column.getKey().getId());
            summary.siteLabels.put(column.getKey().getId(), column.getValue());
        }
    }

    private static Map<Metric, Double> values(Site site, Map<String, ComponentInfo> byType, Map<String, TemplateInfo> templates,
            Set<String> missingTemplates) {
        Map<Metric, Double> values = new HashMap<Metric, Double>();
        values.put(Metric.COMPONENTS_TOTAL, number(site.components.size()));
        if (!site.components.isEmpty()) {
            int custom = 0;
            long quality = 0;
            for (String type : site.components) {
                ComponentInfo c = byType.get(type);
                custom += Rules.is(c, Classification.CUSTOM) ? 1 : 0;
                quality += ComponentQuality.score(c);
            }
            values.put(Metric.CUSTOM_SHARE, Double.valueOf(SummaryCalculator.round(custom * 100.0 / site.components.size())));
            values.put(Metric.QUALITY, Double.valueOf(SummaryCalculator.round((double) quality / site.components.size())));
        }
        int used = 0;
        int staticTemplates = 0;
        int missing = 0;
        int notReleased = 0;
        for (String path : site.templates) {
            TemplateInfo t = templates.get(path);
            if (t != null) {
                used++;
                staticTemplates += Rules.isStaticInUse(t) ? 1 : 0;
                notReleased += Rules.isNotReleasedInUse(t) ? 1 : 0;
            } else if (missingTemplates.contains(path)) {
                missing++;
            }
        }
        values.put(Metric.TEMPLATES_TOTAL, number(used));
        values.put(Metric.STATIC_IN_USE, number(staticTemplates));
        values.put(Metric.NO_TEMPLATE, number(site.withoutTemplate));
        values.put(Metric.UNRESOLVED_TYPES, number(site.missingTypes.size()));
        values.put(Metric.MISSING_TEMPLATES, number(missing));
        values.put(Metric.DISABLED_WITH_PAGES, number(notReleased));
        values.put(Metric.FRAGMENTS_TOTAL, number(site.fragments));
        if (site.fragments > 0) {
            values.put(Metric.FRAGMENTS_UNUSED, Double.valueOf(SummaryCalculator.round(site.unusedFragments * 100.0 / site.fragments)));
        }
        return values;
    }

    private static Double number(int value) {
        return Double.valueOf(value);
    }

    private static Site site(Map<String, Site> sites, String name) {
        Site site = sites.get(name);
        if (site == null) {
            site = new Site();
            sites.put(name, site);
        }
        return site;
    }
}
