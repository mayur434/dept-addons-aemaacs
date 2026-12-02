package com.dept.addons.core.audit.report;

import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.FragmentInfo;
import com.dept.addons.core.audit.result.PageInfo;
import com.dept.addons.core.audit.result.PublishStatus;
import com.dept.addons.core.audit.result.TemplateInfo;
import com.dept.addons.core.audit.result.UnresolvedType;
import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.summary.BusinessSummary;
import com.dept.addons.core.audit.summary.Dates;
import com.dept.addons.core.audit.summary.Metric;
import com.dept.addons.core.audit.summary.Rules;
import com.dept.addons.core.audit.summary.SummaryCalculator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * The one workbook of a run: an overview, the metrics of the summary, then the data behind them. A sheet whose data the run
 * did not read is left out and named on the overview, so that nothing unknown looks like "none". Every figure comes from the
 * {@link BusinessSummary} or from the rows of a sheet, which are chosen by the same {@link Rules}.
 */
final class AuditWorkbook {

    static final String TITLE = "Component Audit";
    static final String OVERVIEW = "Overview";
    static final String METRICS = "Metrics";
    static final String SITES = "Sites";

    private final AuditData data;
    private final BusinessSummary summary;

    private AuditWorkbook(AuditData data) {
        this.data = data;
        this.summary = data.summary;
    }

    /**
     * @param summary the summary calculated from this result
     * @param created when the report is written
     */
    static ReportBook of(AuditResult result, BusinessSummary summary, Instant created) {
        AuditData data = new AuditData(result, summary);
        return new AuditWorkbook(data).build(created);
    }

    /** One sheet and what it shows. */
    private static final class Entry {
        private final TableSheet<?> sheet;
        private final String shows;

        private Entry(TableSheet<?> sheet, String shows) {
            this.sheet = sheet;
            this.shows = shows;
        }
    }

    private ReportBook build(Instant created) {
        DetailSheets details = new DetailSheets(data);
        FindingSheets findings = new FindingSheets(data);
        List<Entry> entries = new ArrayList<Entry>();
        List<String> left = new ArrayList<String>();
        // the issues are listed first, because the metrics link to their rows, and stand last
        TableSheet<FindingSheets.Issue> issues = findings.issues();

        TableSheet<BusinessSummary.Value> metrics = metrics(issues);
        entries.add(new Entry(metrics, "Every measure with its rating, target, how it is counted and what to do"));
        if (!summary.sites.isEmpty()) {
            entries.add(new Entry(sites(), "The main figures of each site, and which sites use whose components"));
        } else {
            left.add(SITES + ": no content was read.");
        }
        if (data.components) {
            entries.add(new Entry(details.components(), "One row per project component: type, "
                    + (data.usage ? "usage, " : "") + "dialog, quality and cloud readiness"));
        } else {
            left.add(DetailSheets.COMPONENTS + ": components were not read.");
        }
        if (data.usage) {
            entries.add(new Entry(details.usage(), "Every page" + (data.templates ? ", template" : "")
                    + (data.fragments ? " and Experience Fragment" : "") + " each component is used in"));
        } else {
            left.add(DetailSheets.USAGE + ": the use of components was not read.");
        }
        if (data.pages) {
            entries.add(new Entry(details.pages(), "One row per page: status, template and what it holds"));
        } else {
            left.add(DetailSheets.PAGES + ": pages were not read.");
        }
        if (data.templates) {
            entries.add(new Entry(details.templates(), "One row per template: status, pages that use it and what it allows"));
        } else {
            left.add(DetailSheets.TEMPLATES + ": templates were not read.");
        }
        if (data.fragments) {
            entries.add(new Entry(details.fragments(), "One row per Experience Fragment and where it is included"));
        } else {
            left.add(DetailSheets.FRAGMENTS + ": Experience Fragments were not read.");
        }
        if (data.components && data.result.components.duplicatesChecked) {
            entries.add(new Entry(findings.duplicates(), "Identical and similar components, and the copy to keep"));
        } else {
            left.add(FindingSheets.DUPLICATES + ": component files were not compared.");
        }
        entries.add(new Entry(issues, "One row for each thing a measure counts as a problem, red first"));

        ReportBook book = new ReportBook(TITLE, Labels.contentRead(data.result.contentReadAt));
        book.add(overview(created, entries, left, book.contentRead));
        for (Entry entry : entries) {
            book.add(entry.sheet);
        }
        return book;
    }

    private static boolean has(List<Entry> entries, String sheet) {
        for (Entry entry : entries) {
            if (entry.sheet.name.equals(sheet)) {
                return true;
            }
        }
        return false;
    }

    private static Object shown(double value, String unit) {
        if (Metric.Unit.PERCENT.getId().equals(unit)) {
            return new Cell.Percent(value);
        }
        if (Metric.Unit.COUNT.getId().equals(unit)) {
            return Integer.valueOf((int) Math.round(value));
        }
        return Double.valueOf(value);
    }

    private static Object shown(BusinessSummary.Value value) {
        return shown(value.value, value.unit);
    }

    private static String areaLabel(String id) {
        for (Metric.Area area : Metric.Area.values()) {
            if (area.getId().equals(id)) {
                return area.getLabel();
            }
        }
        return id;
    }

    /** What a share or a number of components with a copy stands for; "" for a value that says it all. */
    private static String basis(BusinessSummary.Value value) {
        if (value.count != null) {
            return value.count + " of " + value.total;
        }
        if (value.pairs != null) {
            return Labels.count(value.pairs.intValue(), "pair") + " of copies";
        }
        return "";
    }

    private static String target(BusinessSummary.Value value) {
        Metric metric = Metric.fromId(value.id);
        if (metric == null || metric.getAmber() == null && metric.getRed() == null) {
            return "No target";
        }
        return Character.toUpperCase(value.benchmark.charAt(0)) + value.benchmark.substring(1);
    }

    private static String change(String trend) {
        if (trend.isEmpty()) {
            return "";
        }
        if ("same".equals(trend)) {
            return "No change";
        }
        return Character.toUpperCase(trend.charAt(0)) + trend.substring(1);
    }

    private TableSheet<BusinessSummary.Value> metrics(TableSheet<FindingSheets.Issue> issues) {
        TableSheet<BusinessSummary.Value> sheet = new TableSheet<BusinessSummary.Value>(METRICS,
                Labels.count(summary.metrics.size(), "measure") + ". " + Labels.contentRead(summary.contentReadAt) + ".",
                "This audit produced no measures.", summary.metrics);
        sheet.note = "Each rated measure adds points to its area: green 100, amber 50 to 79, red 0 to 49, lower the further the "
                + "value is beyond its limit. An area scores the average of its rated measures and the overall score is the "
                + "average of the areas. Measures without a target are for information. Effort: S small, M medium, L large.";
        sheet.column("Area", v -> areaLabel(v.area)).max(22);
        sheet.column("Measure", v -> v.label).max(38).look(v -> Look.STRONG);
        sheet.column("Value", AuditWorkbook::shown);
        sheet.column("Based on", AuditWorkbook::basis).max(18);
        sheet.column("Rating", v -> Labels.rating(v.status)).max(16).look(v -> Labels.look(v.status));
        sheet.column("Points", v -> BusinessSummary.NONE.equals(v.status) ? ""
                : String.valueOf(SummaryCalculator.points(Metric.fromId(v.id), v.value, v.status))).max(10);
        sheet.column("Target", AuditWorkbook::target).max(20);
        if (!summary.previousRunId.isEmpty()) {
            sheet.column("Previous value", v -> v.previousValue == null ? "" : shown(v.previousValue.doubleValue(), v.unit));
            sheet.column("Change", v -> change(v.trend)).max(12);
        }
        sheet.column("How it is counted", v -> Metric.fromId(v.id).getDefinition()).max(48);
        sheet.column("What to do", v -> v.action).max(34);
        sheet.column("Effort", v -> v.effort).centred();
        sheet.column("Rows behind it", v -> {
            String target = details(v, issues);
            return target == null ? "" : new Cell.Link("See " + target, target);
        }).max(30);
        return sheet;
    }

    /** The sheet that lists what a metric counts; null when none does. */
    private String details(BusinessSummary.Value value, TableSheet<FindingSheets.Issue> issues) {
        Metric metric = Metric.fromId(value.id);
        if (metric == Metric.EXACT_DUPLICATES || metric == Metric.NEAR_DUPLICATES) {
            return value.value > 0 ? FindingSheets.DUPLICATES : null;
        }
        for (FindingSheets.Issue issue : issues.items) {
            if (issue.issue.equals(metric.getLabel())) {
                return FindingSheets.ISSUES;
            }
        }
        if (metric == Metric.TEMPLATES_TOTAL) {
            return DetailSheets.TEMPLATES;
        }
        if (metric == Metric.FRAGMENTS_TOTAL) {
            return DetailSheets.FRAGMENTS;
        }
        return metric.getArea() == Metric.Area.COMPONENTS || metric == Metric.LOW_USE || metric == Metric.SHARED_NAMES
                ? DetailSheets.COMPONENTS : null;
    }

    private TableSheet<BusinessSummary.SiteRow> sites() {
        boolean pages = false;
        for (BusinessSummary.SiteRow row : summary.sites) {
            pages |= row.pages > 0;
        }
        String subtitle = Labels.count(summary.sites.size(), "site") + ". Each figure counts what that site's own pages and "
                + "fragments use, so something shared counts for every site that uses it.";
        if (!data.allPages()) {
            subtitle += " Pages: " + Labels.pageStatus(data.result.pageStatus).toLowerCase(java.util.Locale.ROOT)
                    + " (page status filter).";
        }
        TableSheet<BusinessSummary.SiteRow> sheet =
                new TableSheet<BusinessSummary.SiteRow>(SITES, subtitle, "No sites.", summary.sites);
        sheet.column("Site", row -> row.site).max(34).min(30).look(row -> Look.STRONG);
        if (pages) {
            sheet.column("Pages", row -> row.pages).min(12);
            sheet.column("Live pages", row -> row.livePages).min(12);
        }
        for (String id : summary.siteMetrics) {
            Metric metric = Metric.fromId(id);
            String unit = metric == null ? Metric.Unit.COUNT.getId() : metric.getUnit().getId();
            String label = summary.siteLabels.containsKey(id) ? summary.siteLabels.get(id)
                    : metric == null ? id : metric.getLabel();
            sheet.column(label, row -> row.values.get(id) == null ? XlsxWriter.NOT_APPLICABLE : shown(row.values.get(id).doubleValue(), unit))
                    .min(14);
        }
        if (!summary.projectUse.isEmpty()) {
            TableSheet<BusinessSummary.ProjectUse> use = new TableSheet<BusinessSummary.ProjectUse>("Use across projects",
                    "Which sites use whose components, directly or through components built on them", "",
                    summary.projectUse);
            // one text column, which stands under the sites: a second one would stretch a column of figures above
            use.column("Which site uses whose components", u -> u.usingSite + " uses " + u.ownerProject).max(60)
                    .look(u -> Look.STRONG);
            use.column("Components used", u -> u.components);
            use.column("Live pages", u -> u.livePages);
            use.column("Pages not live", u -> u.notLivePages);
            sheet.appendix = use;
        }
        return sheet;
    }

    // The overview: a grid of six columns.
    private static final int[] GRID = {48, 14, 18, 58, 9, 28};

    private TextSheet overview(Instant created, List<Entry> entries, List<String> left, String contentRead) {
        TextSheet sheet = new TextSheet(OVERVIEW, GRID);
        sheet.title(TITLE).subtitle(String.join(", ", summary.projects) + "  |  " + contentRead).blank();
        facts(sheet, created);
        health(sheet, entries);
        attention(sheet, entries);
        figures(sheet, entries);
        contents(sheet, entries, left);
        coverage(sheet);
        return sheet;
    }

    private static void fact(TextSheet sheet, String name, Object value) {
        sheet.row(Cell.of(name, Look.LABEL), Cell.of(value).across(GRID.length - 1));
    }

    private static void filter(TextSheet sheet, String name, List<String> values) {
        if (!values.isEmpty()) {
            fact(sheet, name, DetailSheets.named(values));
        }
    }

    private void facts(TextSheet sheet, Instant created) {
        AuditResult result = data.result;
        sheet.section("This audit");
        fact(sheet, "Projects", String.join(", ", result.projects));
        Instant read = Dates.parse(result.contentReadAt);
        fact(sheet, "Content read (UTC)", read != null ? read : "No content was read (component code only)");
        fact(sheet, "Report created (UTC)", created);
        if (data.pages || data.fragments) {
            fact(sheet, "Pages included", Labels.pageStatus(result.pageStatus));
        }
        filter(sheet, "Content folders", result.contentRoots);
        filter(sheet, "Experience Fragment folders", result.experienceFragmentRoots);
        filter(sheet, "Folders left out", result.leaveOutFolders);
        filter(sheet, "Folders read as a sample", result.sampledFolders);
        filter(sheet, "Component filter", result.componentFilter);
        filter(sheet, "Component group filter", result.componentGroupFilter);
        filter(sheet, "Template filter", result.templateFilter);
        fact(sheet, "Run", result.runId);
        sheet.blank();
    }

    private void health(TextSheet sheet, List<Entry> entries) {
        sheet.section("Health");
        Object score = summary.overallScore == null ? XlsxWriter.NOT_APPLICABLE : summary.overallScore;
        sheet.row(Cell.of("Overall health score (0 to 100)", Look.LABEL), Cell.of(score, Look.HERO),
                Cell.of(Labels.health(summary.overallStatus), Labels.look(summary.overallStatus)),
                Cell.of("The average of the area scores below. " + Labels.healthBands()).across(3));
        sheet.blank();
        sheet.header("Area", "Score", "Health", "Rated measures behind the score", Cell.of("Details", Look.HEADER).across(2));
        for (BusinessSummary.AreaScore area : summary.areas) {
            int green = 0;
            int amber = 0;
            int red = 0;
            for (BusinessSummary.Value value : summary.metrics) {
                if (area.id.equals(value.area)) {
                    green += BusinessSummary.GREEN.equals(value.status) ? 1 : 0;
                    amber += BusinessSummary.AMBER.equals(value.status) ? 1 : 0;
                    red += BusinessSummary.RED.equals(value.status) ? 1 : 0;
                }
            }
            String behind = green + amber + red == 0 ? "No rated measure: figures for information only"
                    : red + " red, " + amber + " amber, " + green + " green";
            sheet.row(Cell.of(area.label, Look.STRONG), area.score == null ? Cell.of(XlsxWriter.NOT_APPLICABLE, Look.MUTED) : Cell.of(area.score),
                    Cell.of(Labels.health(area.status), Labels.look(area.status)), behind,
                    Cell.of(new Cell.Link("See " + METRICS, METRICS)).across(2));
        }
        sheet.blank();
    }

    private void attention(TextSheet sheet, List<Entry> entries) {
        sheet.page().section("What needs attention");
        List<BusinessSummary.Value> attention = new ArrayList<BusinessSummary.Value>();
        for (String status : new String[] {BusinessSummary.RED, BusinessSummary.AMBER}) {
            for (BusinessSummary.Value value : summary.metrics) {
                if (status.equals(value.status)) {
                    attention.add(value);
                }
            }
        }
        if (attention.isEmpty()) {
            sheet.text("Nothing is rated red or amber.").blank();
            return;
        }
        TableSheet<?> issues = (TableSheet<?>) entries.get(entries.size() - 1).sheet;
        sheet.header("Finding", "Value", "Rating", "What to do", "Effort", "Where to look");
        for (BusinessSummary.Value value : attention) {
            @SuppressWarnings("unchecked")
            String target = details(value, (TableSheet<FindingSheets.Issue>) issues);
            if (target == null || !has(entries, target)) {
                target = METRICS;
            }
            String basis = basis(value);
            sheet.row(Cell.of(basis.isEmpty() ? value.label : value.label + " (" + basis + ")", Look.STRONG),
                    Cell.of(shown(value)), Cell.of(Labels.rating(value.status), Labels.look(value.status)), value.action,
                    Cell.of(value.effort), new Cell.Link("See " + target, target));
        }
        sheet.blank();
    }

    private static void figure(TextSheet sheet, List<Entry> entries, String name, int count, String meaning, String target) {
        Object link = has(entries, target) ? new Cell.Link("See " + target, target) : "";
        sheet.row(Cell.of(name, Look.STRONG), Cell.of(Integer.valueOf(count)), Cell.of(meaning).across(3), link);
    }

    /** Counts of what the sheets list; each equals the rows of its sheet, or the rows a filter of the sheet leaves. */
    private void figures(TextSheet sheet, List<Entry> entries) {
        AuditResult result = data.result;
        sheet.section("Headline figures").header("Figure", "Count", Cell.of("What it counts", Look.HEADER).across(3), "Sheet");
        if (!summary.sites.isEmpty()) {
            figure(sheet, entries, "Sites", summary.sites.size(), "Sites with pages or Experience Fragments in this audit",
                    SITES);
        }
        if (data.components) {
            figure(sheet, entries, "Components", data.sorted.size(), "Components of the audited projects",
                    DetailSheets.COMPONENTS);
            if (data.usage && data.judgesUnused) {
                int unused = 0;
                for (ComponentInfo c : data.sorted) {
                    unused += ComponentUsage.UNUSED.equals(Rules.usageStatus(data.usageByType.get(c.resourceType))) ? 1 : 0;
                }
                figure(sheet, entries, "Unused components", unused,
                        "All types: nowhere in the content read (filter Usage = Unused)", DetailSheets.COMPONENTS);
            }
        }
        if (data.pages) {
            int live = 0;
            for (PageInfo page : result.pages) {
                live += PublishStatus.isLive(page.status) ? 1 : 0;
            }
            String which = data.allPages() ? "" : " (" + Labels.pageStatus(result.pageStatus) + ")";
            figure(sheet, entries, "Pages" + which, result.pages.size(), "Pages listed in the selected content folders",
                    DetailSheets.PAGES);
            figure(sheet, entries, "Live pages", live, "Published pages among them, changed or not since",
                    DetailSheets.PAGES);
        }
        if (data.templates) {
            int unused = 0;
            for (TemplateInfo template : result.templates) {
                unused += Rules.isUnused(template) ? 1 : 0;
            }
            figure(sheet, entries, "Templates", result.templates.size(), "Editable and static templates",
                    DetailSheets.TEMPLATES);
            if (data.judgesUnused) {
                // the words follow the Templates sheet: "unused" only when the fragments were read too
            boolean fragments = data.result.fragmentsRead;
            figure(sheet, entries, fragments ? "Unused templates" : "Templates without pages", unused,
                    fragments ? "No page or fragment variation is made from them (filter Usage = " + DetailSheets.UNUSED + ")"
                            : "Filter Usage = No pages", DetailSheets.TEMPLATES);
            }
        }
        if (data.fragments) {
            int unused = 0;
            for (FragmentInfo fragment : result.fragments) {
                unused += Rules.isUnused(fragment) ? 1 : 0;
            }
            figure(sheet, entries, "Experience Fragments", result.fragments.size(), "Fragments with their variations",
                    DetailSheets.FRAGMENTS);
            if (data.judgesUnused) {
                figure(sheet, entries, "Unused Experience Fragments", unused, "Included by no page, template or fragment",
                        DetailSheets.FRAGMENTS);
            }
        }
        BusinessSummary.Duplication copies = summary.duplication;
        if (copies != null) {
            figure(sheet, entries, "Components with an identical copy", copies.identicalComponents, "Making "
                    + Labels.count(copies.identicalPairs, "identical pair") + "; each component is listed once",
                    FindingSheets.DUPLICATES);
            figure(sheet, entries, "Components with a near-identical copy", copies.nearComponents, "In "
                    + Labels.count(copies.nearPairs, "pair") + " with " + Rules.NEAR_SIMILARITY + "% to 99% of files in common",
                    FindingSheets.DUPLICATES);
            figure(sheet, entries, "Components with a similar copy", copies.similarComponents, "In "
                    + Labels.count(copies.similarPairs, "pair") + " with less than " + Rules.NEAR_SIMILARITY
                    + "% in common; not part of any measure", FindingSheets.DUPLICATES);
        }
        if (Rules.looksForMissingTypes(result)) {
            int missing = 0;
            for (UnresolvedType type : result.unresolvedTypes) {
                missing += UnresolvedType.UNRESOLVED.equals(type.kind) ? 1 : 0;
            }
            figure(sheet, entries, "Missing components used in content", missing,
                    "Resource types that content uses and nothing defines", FindingSheets.ISSUES);
        }
        figure(sheet, entries, "Rows on the Issues sheet", entries.get(entries.size() - 1).sheet.items.size(),
                "Every finding to work through", FindingSheets.ISSUES);
        sheet.blank();
    }

    private void contents(TextSheet sheet, List<Entry> entries, List<String> left) {
        sheet.section("Contents").header("Sheet", "Rows", Cell.of("What it shows", Look.HEADER).across(4));
        for (Entry entry : entries) {
            sheet.row(new Cell.Link(entry.sheet.name, entry.sheet.name), Integer.valueOf(entry.sheet.items.size()),
                    Cell.of(entry.shows).across(4));
        }
        if (!left.isEmpty()) {
            sheet.blank().header(Cell.of("Not included in this audit", Look.HEADER).across(GRID.length));
            for (String line : left) {
                sheet.row(Cell.of(line).across(GRID.length));
            }
        }
        sheet.blank();
    }

    private void coverage(TextSheet sheet) {
        sheet.section("What the figures cover");
        for (String note : summary.notes) {
            // the summary points its readers here; here the points follow
            if (!note.startsWith("The audit workbook explains")) {
                sheet.text(note);
            }
        }
        for (String warning : data.result.warnings) {
            sheet.text(warning);
        }
        sheet.blank().text("Confidential");
    }
}
