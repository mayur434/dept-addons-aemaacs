package com.dept.addons.core.audit.report;

import com.dept.addons.core.audit.PageStatusFilter;
import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.FragmentInfo;
import com.dept.addons.core.audit.result.PageInfo;
import com.dept.addons.core.audit.result.TemplateInfo;
import com.dept.addons.core.audit.summary.BusinessSummary;
import com.dept.addons.core.audit.summary.Rules;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The result of a run and its summary, with what the sheets look things up by. */
final class AuditData {

    final AuditResult result;
    final BusinessSummary summary;
    final boolean components;
    final boolean usage;
    final boolean templates;
    final boolean fragments;
    /** Whether the run lists pages: a run about Experience Fragments only names some, which are not the pages of a site. */
    final boolean pages;
    final boolean judgesUnused;
    /** By project, then title. */
    final List<ComponentInfo> sorted = new ArrayList<ComponentInfo>();
    final Map<String, ComponentInfo> componentByType = new HashMap<String, ComponentInfo>();
    final Map<String, ComponentUsage> usageByType;
    final Map<String, PageInfo> pageByPath = new HashMap<String, PageInfo>();
    final Map<String, TemplateInfo> templateByPath = new HashMap<String, TemplateInfo>();
    final Map<String, FragmentInfo> fragmentByPath = new HashMap<String, FragmentInfo>();

    AuditData(AuditResult result, BusinessSummary summary) {
        this.result = result;
        this.summary = summary;
        this.components = Rules.componentsRead(result);
        this.usage = result.usageRead;
        this.templates = result.templatesRead;
        this.fragments = result.fragmentsRead;
        this.pages = usage || templates;
        this.judgesUnused = Rules.judgesUnused(result);
        this.usageByType = Rules.usageByType(result);
        if (components) {
            sorted.addAll(result.components.components);
            final Collator collator = Collator.getInstance(Locale.ROOT);
            Collections.sort(sorted, new Comparator<ComponentInfo>() {
                @Override
                public int compare(ComponentInfo a, ComponentInfo b) {
                    int order = collator.compare(a.site, b.site);
                    if (order == 0) {
                        order = collator.compare(name(a), name(b));
                    }
                    return order != 0 ? order : a.resourceType.compareTo(b.resourceType);
                }
            });
            for (ComponentInfo c : sorted) {
                componentByType.put(c.resourceType, c);
            }
        }
        for (PageInfo page : result.pages) {
            pageByPath.put(page.path, page);
        }
        for (TemplateInfo template : result.templates) {
            templateByPath.put(template.path, template);
        }
        for (FragmentInfo fragment : result.fragments) {
            fragmentByPath.put(fragment.path, fragment);
        }
    }

    boolean allPages() {
        return !PageStatusFilter.LIVE.getId().equals(result.pageStatus)
                && !PageStatusFilter.NOT_LIVE.getId().equals(result.pageStatus);
    }

    static String last(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    static String name(ComponentInfo c) {
        return c.title == null || c.title.isEmpty() ? last(c.resourceType) : c.title;
    }

    /** The name of the component of a resource type: its title, or the last part of the type. */
    String componentName(String resourceType) {
        ComponentInfo c = componentByType.get(resourceType);
        return c == null ? last(resourceType) : name(c);
    }

    static String name(PageInfo page) {
        return page.title.isEmpty() ? last(page.path) : page.title;
    }

    static String name(TemplateInfo template) {
        if (!template.title.isEmpty()) {
            return template.title;
        }
        return template.name.isEmpty() ? last(template.path) : template.name;
    }

    /** The name of the template at a path; "" for no path. */
    String templateName(String path) {
        if (path == null || path.isEmpty()) {
            return "";
        }
        TemplateInfo template = templateByPath.get(path);
        return template == null ? last(path) : name(template);
    }

    static String name(FragmentInfo fragment) {
        return fragment.title.isEmpty() ? last(fragment.path) : fragment.title;
    }

    String fragmentName(String path) {
        FragmentInfo fragment = fragmentByPath.get(path);
        return fragment == null ? last(path) : name(fragment);
    }

    /** The folder below {@code /apps}, {@code /conf} or {@code /content} a path belongs to. */
    static String project(String path) {
        String[] parts = path.split("/");
        if (parts.length > 3 && "experience-fragments".equals(parts[2])) {
            return parts[3];
        }
        return parts.length > 2 ? parts[2] : "";
    }
}
