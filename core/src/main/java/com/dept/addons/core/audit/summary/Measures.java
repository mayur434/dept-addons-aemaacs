package com.dept.addons.core.audit.summary;

import com.dept.addons.core.audit.component.Classification;
import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.component.CrossSiteEntry;
import com.dept.addons.core.audit.component.Duplicate;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.FragmentInfo;
import com.dept.addons.core.audit.result.TemplateInfo;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The values of the metrics for a run, each defined once here. A metric is only present when the run read what it is
 * computed from; "custom", "overlay" and so on are the classifications of the components. {@link Rules} holds the rules,
 * and {@link Metric#getDefinition()} says each value in words.
 */
final class Measures {

    /** One value; {@code count} and {@code total} are set for a share only. */
    static final class Measure {
        final double value;
        final Integer count;
        final Integer total;

        private Measure(double value, Integer count, Integer total) {
            this.value = value;
            this.count = count;
            this.total = total;
        }
    }

    private final Map<Metric, Measure> values = new EnumMap<Metric, Measure>(Metric.class);

    private Measures() {
    }

    static Map<Metric, Measure> of(AuditResult result) {
        Measures measures = new Measures();
        boolean components = Rules.componentsRead(result);
        if (components) {
            measures.components(result.components.components);
            measures.duplication(result);
        }
        if (components && result.usageRead) {
            measures.usage(result);
        }
        if (result.templatesRead) {
            measures.templates(result);
        }
        if (result.fragmentsRead) {
            measures.fragments(result);
        }
        if (Rules.looksForMissingTypes(result)) {
            measures.count(Metric.UNRESOLVED_TYPES, SummaryCalculator.missingTypes(result));
        }
        return measures.values;
    }

    private void count(Metric metric, int value) {
        values.put(metric, new Measure(value, null, null));
    }

    private void share(Metric metric, int count, int total) {
        if (total > 0) {
            values.put(metric, new Measure(SummaryCalculator.round(count * 100.0 / total), Integer.valueOf(count),
                    Integer.valueOf(total)));
        }
    }

    private void components(List<ComponentInfo> components) {
        int custom = 0;
        int proxy = 0;
        int overlay = 0;
        long quality = 0;
        int noDialog = 0;
        int noGroup = 0;
        int jsp = 0;
        int classic = 0;
        int deprecated = 0;
        int oldCore = 0;
        int deep = 0;
        for (ComponentInfo c : components) {
            custom += Rules.is(c, Classification.CUSTOM) ? 1 : 0;
            overlay += Rules.is(c, Classification.OOTB) ? 1 : 0;
            proxy += Rules.is(c, Classification.PROXIED) || Rules.is(c, Classification.PROXIED_CUSTOMIZED) ? 1 : 0;
            quality += ComponentQuality.score(c);
            noDialog += Rules.isWithoutDialog(c) ? 1 : 0;
            noGroup += Rules.isWithoutGroup(c) ? 1 : 0;
            jsp += Rules.isJspOnly(c) ? 1 : 0;
            classic += c.hasClassicDialog ? 1 : 0;
            deprecated += Rules.isDeprecated(c) ? 1 : 0;
            oldCore += Rules.isOnOldCore(c) ? 1 : 0;
            deep += Rules.isDeeplyInherited(c) ? 1 : 0;
        }
        int total = components.size();
        count(Metric.COMPONENTS_TOTAL, total);
        share(Metric.CUSTOM_SHARE, custom, total);
        share(Metric.PROXY_SHARE, proxy, total);
        share(Metric.OOTB_SHARE, overlay, total);
        if (total > 0) {
            values.put(Metric.QUALITY, new Measure(SummaryCalculator.round((double) quality / total), null, null));
        }
        count(Metric.NO_DIALOG, noDialog);
        count(Metric.NO_GROUP, noGroup);
        count(Metric.JSP, jsp);
        count(Metric.CLASSIC_DIALOGS, classic);
        count(Metric.OVERLAYS, overlay);
        count(Metric.DEPRECATED, deprecated);
        count(Metric.OLD_CORE, oldCore);
        count(Metric.DEEP_INHERITANCE, deep);
    }

    private void duplication(AuditResult result) {
        if (!result.components.duplicatesChecked) {
            return;
        }
        // the components, not the pairs: three identical copies are three pairs but three components
        Set<String> exact = new HashSet<String>();
        Set<String> near = new HashSet<String>();
        for (Duplicate d : result.components.duplicates) {
            Set<String> involved = Rules.isIdentical(d) ? exact : Rules.isNearIdentical(d) ? near : null;
            if (involved != null) {
                involved.add(d.componentA);
                involved.add(d.componentB);
            }
        }
        count(Metric.EXACT_DUPLICATES, exact.size());
        count(Metric.NEAR_DUPLICATES, near.size());
        // with one project there is no other to share a name with, so nothing was compared
        if (result.projects.size() > 1) {
            int shared = 0;
            for (CrossSiteEntry entry : result.components.crossSiteReuse) {
                shared += entry.sites.size() > 1 ? 1 : 0;
            }
            count(Metric.SHARED_NAMES, shared);
        }
    }

    private void usage(AuditResult result) {
        // with a template filter, what is on no page read may be used on a page that was not
        if (!Rules.judgesUnused(result)) {
            return;
        }
        Map<String, ComponentUsage> usage = Rules.usageByType(result);
        int custom = 0;
        int unusedCustom = 0;
        int lowUse = 0;
        int unusedAllowed = 0;
        for (ComponentInfo c : result.components.components) {
            ComponentUsage u = usage.get(c.resourceType);
            custom += Rules.is(c, Classification.CUSTOM) ? 1 : 0;
            unusedCustom += Rules.isUnusedCustom(c, u) ? 1 : 0;
            lowUse += Rules.isRarelyUsed(u) ? 1 : 0;
            unusedAllowed += Rules.isUnusedButOffered(c, u) ? 1 : 0;
        }
        share(Metric.UNUSED_CUSTOM, unusedCustom, custom);
        count(Metric.LOW_USE, lowUse);
        // without the template policies nobody looked at what authors are offered
        if (result.templatesRead) {
            count(Metric.UNUSED_ALLOWED, unusedAllowed);
        }
    }

    private void templates(AuditResult result) {
        int unused = 0;
        int staticInUse = 0;
        int notReleased = 0;
        for (TemplateInfo t : result.templates) {
            unused += Rules.isUnused(t) ? 1 : 0;
            staticInUse += Rules.isStaticInUse(t) ? 1 : 0;
            notReleased += Rules.isNotReleasedInUse(t) ? 1 : 0;
        }
        count(Metric.TEMPLATES_TOTAL, result.templates.size());
        count(Metric.TEMPLATES_UNUSED, unused);
        count(Metric.STATIC_IN_USE, staticInUse);
        // with a template filter, pages without a template were never read
        if (result.templateFilter.isEmpty()) {
            int without = 0;
            for (int i = 0; i < result.pages.size(); i++) {
                without += result.pages.get(i).template.isEmpty() ? 1 : 0;
            }
            count(Metric.NO_TEMPLATE, without);
        }
        count(Metric.MISSING_TEMPLATES, result.unresolvedTemplates.size());
        count(Metric.DISABLED_WITH_PAGES, notReleased);
    }

    private void fragments(AuditResult result) {
        int unused = 0;
        for (FragmentInfo f : result.fragments) {
            unused += Rules.isUnused(f) ? 1 : 0;
        }
        count(Metric.FRAGMENTS_TOTAL, result.fragments.size());
        if (Rules.judgesUnused(result)) {
            share(Metric.FRAGMENTS_UNUSED, unused, result.fragments.size());
        }
    }
}
