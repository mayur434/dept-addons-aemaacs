package com.dept.addons.core.audit.summary;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.PageStatusFilter;
import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.PageInfo;
import com.dept.addons.core.audit.result.PublishStatus;
import com.dept.addons.core.audit.component.Duplicate;
import com.dept.addons.core.audit.result.UnresolvedType;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Turns the result of a run into its {@link BusinessSummary}. No repository access; the same input gives the same summary,
 * and the workbook is built from it, so the console, the email and the workbook agree. {@link Rules} defines every word.
 *
 * <p><b>Status.</b> A value is red when it is beyond the red threshold (above it, or below it for a metric where lower is
 * worse), else amber when beyond the amber threshold, else green. A metric with neither threshold has no status. The
 * thresholds are those of {@link Metric}.
 *
 * <p><b>Health score.</b> A metric with a status adds points that follow its status and how far it is beyond its limit
 * ({@link #points}): green 100; amber 50 to 79, falling as the value goes from the amber to the red limit; red 0 to 49,
 * falling the further it is beyond the red limit. So one red measure lowers its area in proportion, and a measure that is
 * barely red scores much higher than one that is far beyond. The score of an area is the average of its metrics, the overall
 * score the average of the area scores; both are rounded to whole numbers. An area without such a metric has no score. A
 * score of {@value #GOOD_SCORE} or more is green, one of {@value #FAIR_SCORE} or more amber, a lower one red.
 *
 * <p><b>Trend.</b> Against the earlier summary given: {@code same}; else {@code better} or {@code worse} for a metric with
 * a status, {@code up} or {@code down} for one without.
 */
public final class SummaryCalculator {

    /** A health score from here on is good (green). */
    public static final int GOOD_SCORE = 80;
    /** A health score from here on needs attention (amber); below it, it is at risk (red). */
    public static final int FAIR_SCORE = 50;

    private static final int TOP = 10;
    /** The best an amber measure scores, and the best a red one: the colour of its area never reads better than its status. */
    private static final int AMBER_BEST = 79;
    private static final int RED_BEST = 49;
    /** How many amber points are lost between the amber and the red limit. */
    private static final int AMBER_SPAN = 29;

    private SummaryCalculator() {
    }

    /** @param previous the summary to compare with, or null for no trend */
    public static BusinessSummary calculate(String runId, AuditResult result, BusinessSummary previous) {
        BusinessSummary summary = new BusinessSummary();
        summary.runId = runId;
        summary.focus = result.focus;
        summary.projects = new ArrayList<String>(result.projects);
        summary.contentReadAt = result.contentReadAt;
        if (previous != null) {
            summary.previousRunId = previous.runId;
            summary.previousContentReadAt = previous.contentReadAt;
        }
        duplication(summary, result);
        metrics(summary, result, previous);
        scores(summary);
        SiteMatrix.fill(summary, result);
        if (Rules.componentsRead(result) && result.usageRead) {
            topComponents(summary, result);
            projectUse(summary, result);
        }
        notes(summary, result);
        return summary;
    }

    static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }

    /** The missing resource types used in content; deprecated ones are listed apart. */
    static int missingTypes(AuditResult result) {
        int count = 0;
        for (UnresolvedType type : result.unresolvedTypes) {
            count += UnresolvedType.UNRESOLVED.equals(type.kind) ? 1 : 0;
        }
        return count;
    }

    private static void metrics(BusinessSummary summary, AuditResult result, BusinessSummary previous) {
        Map<String, Double> before = new HashMap<String, Double>();
        if (previous != null) {
            for (BusinessSummary.Value value : previous.metrics) {
                before.put(value.id, Double.valueOf(value.value));
            }
        }
        Map<Metric, Measures.Measure> measures = Measures.of(result);
        // in the order of the catalogue, which groups them by area
        for (Metric metric : Metric.values()) {
            Measures.Measure measure = measures.get(metric);
            if (measure == null) {
                continue;
            }
            Double amber = metric.getAmber();
            Double red = metric.getRed();
            BusinessSummary.Value value = new BusinessSummary.Value();
            value.id = metric.getId();
            value.area = metric.getArea().getId();
            value.label = metric.getLabel();
            value.unit = metric.getUnit().getId();
            value.value = measure.value;
            value.count = measure.count;
            value.total = measure.total;
            if (summary.duplication != null && metric == Metric.EXACT_DUPLICATES) {
                value.pairs = Integer.valueOf(summary.duplication.identicalPairs);
            } else if (summary.duplication != null && metric == Metric.NEAR_DUPLICATES) {
                value.pairs = Integer.valueOf(summary.duplication.nearPairs);
            }
            value.status = status(measure.value, amber, red, metric.isLowerWorse());
            value.benchmark = words(metric, amber, red);
            value.impact = metric.getImpact();
            value.action = metric.getAction();
            value.effort = metric.getEffort();
            Double earlier = before.get(metric.getId());
            if (earlier != null) {
                value.previousValue = earlier;
                value.trend = trend(measure.value, earlier.doubleValue(), value.status, metric.isLowerWorse());
            }
            summary.metrics.add(value);
        }
    }

    static String status(double value, Double amber, Double red, boolean lowerIsWorse) {
        if (amber == null && red == null) {
            return BusinessSummary.NONE;
        }
        if (beyond(value, red, lowerIsWorse)) {
            return BusinessSummary.RED;
        }
        return beyond(value, amber, lowerIsWorse) ? BusinessSummary.AMBER : BusinessSummary.GREEN;
    }

    private static boolean beyond(double value, Double threshold, boolean lowerIsWorse) {
        if (threshold == null) {
            return false;
        }
        return lowerIsWorse ? value < threshold.doubleValue() : value > threshold.doubleValue();
    }

    private static String words(Metric metric, Double amber, Double red) {
        String side = metric.isLowerWorse() ? " below " : " above ";
        String unit = metric.getUnit() == Metric.Unit.PERCENT ? "%" : "";
        if (red != null && red.equals(amber)) {
            return "red" + side + number(red) + unit;
        }
        List<String> parts = new ArrayList<String>();
        if (amber != null) {
            parts.add("amber" + side + number(amber) + unit);
        }
        if (red != null) {
            parts.add("red" + side + number(red) + unit);
        }
        return String.join(", ", parts);
    }

    private static String number(Double value) {
        return new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(value);
    }

    private static String trend(double value, double earlier, String status, boolean lowerIsWorse) {
        if (Double.compare(value, earlier) == 0) {
            return "same";
        }
        boolean up = value > earlier;
        if (BusinessSummary.NONE.equals(status)) {
            return up ? "up" : "down";
        }
        return up == lowerIsWorse ? "better" : "worse";
    }

    private static void scores(BusinessSummary summary) {
        int areas = 0;
        int sum = 0;
        for (Metric.Area area : Metric.Area.values()) {
            boolean present = false;
            int points = 0;
            int judged = 0;
            for (BusinessSummary.Value value : summary.metrics) {
                if (!area.getId().equals(value.area)) {
                    continue;
                }
                present = true;
                if (!BusinessSummary.NONE.equals(value.status)) {
                    judged++;
                    points += points(Metric.fromId(value.id), value.value, value.status);
                }
            }
            if (!present) {
                continue;
            }
            BusinessSummary.AreaScore score = new BusinessSummary.AreaScore();
            score.id = area.getId();
            score.label = area.getLabel();
            if (judged > 0) {
                score.score = Integer.valueOf((int) Math.round((double) points / judged));
                sum += score.score.intValue();
                areas++;
            }
            score.status = health(score.score);
            summary.areas.add(score);
        }
        summary.overallScore = areas == 0 ? null : Integer.valueOf((int) Math.round((double) sum / areas));
        summary.overallStatus = health(summary.overallScore);
    }

    /**
     * What one metric adds to the score of its area, 0 to 100. Green is 100. Amber is 79 at the amber limit and falls to 50 at
     * the red limit (a metric with no red limit falls the way a red one does). Red is 49 at the red limit and falls towards 0 the
     * further the value is beyond it; the distance counts for half at {@code 5} items, {@code 10} percentage points or
     * {@code 10} score points.
     */
    public static int points(Metric metric, double value, String status) {
        if (BusinessSummary.GREEN.equals(status) || metric == null) {
            return BusinessSummary.GREEN.equals(status) ? 100 : 0;
        }
        boolean lower = metric.isLowerWorse();
        double half = metric.getUnit() == Metric.Unit.COUNT ? 5.0 : 10.0;
        if (BusinessSummary.RED.equals(status)) {
            double beyond = beyondBy(value, metric.getRed(), lower);
            return RED_BEST - (int) Math.round(RED_BEST * (beyond / (beyond + half)));
        }
        Double amber = metric.getAmber();
        Double red = metric.getRed();
        double beyond = beyondBy(value, amber, lower);
        double share = red != null && Math.abs(red.doubleValue() - amber.doubleValue()) > 0
                ? Math.min(1.0, beyond / Math.abs(red.doubleValue() - amber.doubleValue())) : beyond / (beyond + half);
        return AMBER_BEST - (int) Math.round(AMBER_SPAN * share);
    }

    /** How far a value is beyond a limit, never below 0. */
    private static double beyondBy(double value, Double limit, boolean lowerIsWorse) {
        if (limit == null) {
            return 0;
        }
        return Math.max(0, lowerIsWorse ? limit.doubleValue() - value : value - limit.doubleValue());
    }

    /** The colour of a health score; {@link BusinessSummary#NONE} for no score. */
    public static String health(Integer score) {
        if (score == null) {
            return BusinessSummary.NONE;
        }
        if (score.intValue() >= GOOD_SCORE) {
            return BusinessSummary.GREEN;
        }
        return score.intValue() >= FAIR_SCORE ? BusinessSummary.AMBER : BusinessSummary.RED;
    }

    /** How many pairs of each kind there are, and how many different components they involve. */
    private static void duplication(BusinessSummary summary, AuditResult result) {
        if (!Rules.componentsRead(result) || !result.components.duplicatesChecked) {
            return;
        }
        BusinessSummary.Duplication figures = new BusinessSummary.Duplication();
        Set<String> identical = new HashSet<String>();
        Set<String> near = new HashSet<String>();
        Set<String> similar = new HashSet<String>();
        for (Duplicate d : result.components.duplicates) {
            Set<String> involved;
            if (Rules.isIdentical(d)) {
                figures.identicalPairs++;
                involved = identical;
            } else if (Rules.isNearIdentical(d)) {
                figures.nearPairs++;
                involved = near;
            } else {
                figures.similarPairs++;
                involved = similar;
            }
            involved.add(d.componentA);
            involved.add(d.componentB);
        }
        figures.identicalComponents = identical.size();
        figures.nearComponents = near.size();
        figures.similarComponents = similar.size();
        summary.duplication = figures;
    }

    private static void topComponents(BusinessSummary summary, AuditResult result) {
        final Map<String, ComponentUsage> usage = Rules.usageByType(result);
        final boolean notLiveOnly = PageStatusFilter.NOT_LIVE.getId().equals(result.pageStatus);
        final boolean liveOnly = PageStatusFilter.LIVE.getId().equals(result.pageStatus);
        List<ComponentInfo> used = new ArrayList<ComponentInfo>();
        for (ComponentInfo c : result.components.components) {
            ComponentUsage u = usage.get(c.resourceType);
            if (u != null && shownPages(u, liveOnly, notLiveOnly) > 0) {
                used.add(c);
            }
        }
        Collections.sort(used, new Comparator<ComponentInfo>() {
            @Override
            public int compare(ComponentInfo a, ComponentInfo b) {
                ComponentUsage first = usage.get(a.resourceType);
                ComponentUsage second = usage.get(b.resourceType);
                int order = Integer.compare(shownPages(second, liveOnly, notLiveOnly), shownPages(first, liveOnly, notLiveOnly));
                if (order == 0) {
                    order = Integer.compare(second.instances, first.instances);
                }
                return order != 0 ? order : a.resourceType.compareTo(b.resourceType);
            }
        });
        for (ComponentInfo c : used.subList(0, Math.min(TOP, used.size()))) {
            ComponentUsage u = usage.get(c.resourceType);
            BusinessSummary.TopComponent top = new BusinessSummary.TopComponent();
            top.title = BusinessNames.of(c.title);
            top.project = c.site;
            top.pages = shownPages(u, liveOnly, notLiveOnly);
            top.livePages = notLiveOnly ? 0 : u.livePages;
            summary.topComponents.add(top);
        }
    }

    /** The pages of a component that the page status filter shows. */
    private static int shownPages(ComponentUsage u, boolean liveOnly, boolean notLiveOnly) {
        if (liveOnly) {
            return u.livePages;
        }
        return notLiveOnly ? u.notLivePages : Rules.pagesOf(u);
    }

    /**
     * A page uses a component of a project when it holds that component, or one that inherits from it. Each component and
     * each page is counted once per owning project and site.
     */
    private static void projectUse(BusinessSummary summary, AuditResult result) {
        Map<String, ComponentInfo> byType = new HashMap<String, ComponentInfo>();
        for (ComponentInfo c : result.components.components) {
            byType.put(c.resourceType, c);
        }
        Map<String, Map<String, Use>> uses = new TreeMap<String, Map<String, Use>>();
        for (PageInfo page : result.pages) {
            Set<Use> onThisPage = new LinkedHashSet<Use>();
            for (String type : page.components.keySet()) {
                ComponentInfo c = byType.get(type);
                if (c == null) {
                    continue;
                }
                onThisPage.add(use(uses, c.site, page.site, c.resourceType));
                for (String ancestor : c.superTypeChain) {
                    ComponentInfo parent = byType.get(ancestor);
                    if (parent != null) {
                        onThisPage.add(use(uses, parent.site, page.site, parent.resourceType));
                    }
                }
            }
            for (Use use : onThisPage) {
                if (PublishStatus.isLive(page.status)) {
                    use.livePages++;
                } else {
                    use.notLivePages++;
                }
            }
        }
        for (Map.Entry<String, Map<String, Use>> owner : uses.entrySet()) {
            for (Map.Entry<String, Use> site : owner.getValue().entrySet()) {
                BusinessSummary.ProjectUse row = new BusinessSummary.ProjectUse();
                row.ownerProject = owner.getKey();
                row.usingSite = BusinessNames.of(site.getKey());
                row.components = site.getValue().components.size();
                row.livePages = site.getValue().livePages;
                row.notLivePages = site.getValue().notLivePages;
                summary.projectUse.add(row);
            }
        }
    }

    private static final class Use {
        private final Set<String> components = new LinkedHashSet<String>();
        private int livePages;
        private int notLivePages;
    }

    private static Use use(Map<String, Map<String, Use>> uses, String owner, String site, String component) {
        Map<String, Use> sites = uses.get(owner);
        if (sites == null) {
            sites = new TreeMap<String, Use>();
            uses.put(owner, sites);
        }
        Use use = sites.get(site);
        if (use == null) {
            use = new Use();
            sites.put(site, use);
        }
        use.components.add(component);
        return use;
    }

    /** Plain sentences about what the numbers cover. The warnings of the result may name paths, so they are only announced. */
    private static void notes(BusinessSummary summary, AuditResult result) {
        List<String> notes = summary.notes;
        if (PageStatusFilter.LIVE.getId().equals(result.pageStatus)) {
            notes.add("Page numbers show published pages only. Whether something is used or unused is judged on all pages read.");
        } else if (PageStatusFilter.NOT_LIVE.getId().equals(result.pageStatus)) {
            notes.add("Page numbers show unpublished pages only. Whether something is used or unused is judged on all pages read.");
        }
        if (!result.componentFilter.isEmpty() || !result.componentGroupFilter.isEmpty()) {
            notes.add("Only the components chosen for this audit are reported.");
        }
        if (!result.templateFilter.isEmpty()) {
            notes.add("Only the templates chosen for this audit are reported. Only their pages were read, so this audit does "
                    + "not say which components or Experience Fragments are unused.");
        }
        if (result.usageRead && !Rules.looksForMissingTypes(result)) {
            notes.add("Only some components were chosen, so missing and retired building blocks were not looked for.");
        }
        if (AuditFocus.CODE_HEALTH.getId().equals(result.focus)) {
            notes.add("This audit looked at the component code only. It says nothing about pages or how components are used.");
        } else if (AuditFocus.COMPLETE.getId().equals(result.focus) && !result.fragmentsRead) {
            notes.add("Experience Fragments were not included in this audit.");
        }
        if (result.usageRead) {
            int deprecated = result.unresolvedTypes.size() - missingTypes(result);
            if (deprecated > 0) {
                notes.add("Content also uses old AEM building blocks that are being retired (" + deprecated
                        + (deprecated == 1 ? " kind" : " different kinds") + "). Your technical team has the list.");
            }
        }
        if (!result.warnings.isEmpty()) {
            notes.add("The audit workbook explains what these numbers cover and leave out. Your technical team can walk you "
                    + "through it.");
        }
        if (summary.previousRunId.isEmpty()) {
            notes.add("There is no earlier comparable audit, so no trend is shown.");
        } else if (!summary.previousContentReadAt.isEmpty()) {
            notes.add("The trend compares with the audit of content read on " + Dates.words(summary.previousContentReadAt) + ".");
        } else {
            notes.add("The trend compares with an earlier audit of the same projects.");
        }
    }
}
