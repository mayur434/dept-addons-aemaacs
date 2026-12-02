package com.dept.addons.core.audit.summary;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.component.Classification;
import com.dept.addons.core.audit.component.Duplicate;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.FragmentInfo;
import com.dept.addons.core.audit.result.PageInfo;
import com.dept.addons.core.audit.result.PublishStatus;
import com.dept.addons.core.audit.result.TemplateInfo;
import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class SummaryCalculatorTest {

    private static BusinessSummary summary(AuditResult result) {
        return SummaryCalculator.calculate("run-2", result, null);
    }

    private static BusinessSummary.Value value(BusinessSummary summary, Metric metric) {
        for (BusinessSummary.Value value : summary.metrics) {
            if (value.id.equals(metric.getId())) {
                return value;
            }
        }
        return null;
    }

    private static void check(BusinessSummary summary, Metric metric, double expected, String status) {
        BusinessSummary.Value value = value(summary, metric);
        assertNotNull(value, metric.getId());
        assertEquals(expected, value.value, 0.0001, metric.getId());
        assertEquals(status, value.status, metric.getId());
    }

    @Test
    void everyMetricOfACompleteRunHasItsValueAndStatus() {
        BusinessSummary s = summary(SampleResult.complete());

        assertEquals(Metric.values().length, s.metrics.size());
        check(s, Metric.COMPONENTS_TOTAL, 9, "none");
        // custom: hero, banner, promo, bluefern hero
        check(s, Metric.CUSTOM_SHARE, 44.4, "none");
        check(s, Metric.PROXY_SHARE, 55.6, "none");
        check(s, Metric.OOTB_SHARE, 0, "none");
        // 100 + 70 + 70 + 70 + 0 + 30 + 70 + 80 + 70 = 560 over 9
        check(s, Metric.QUALITY, 62.2, "amber");
        check(s, Metric.NO_DIALOG, 1, "none");
        check(s, Metric.NO_GROUP, 1, "none");
        // only the promo box is unused
        check(s, Metric.UNUSED_CUSTOM, 25, "amber");
        BusinessSummary.Value unused = value(s, Metric.UNUSED_CUSTOM);
        assertEquals(Integer.valueOf(1), unused.count);
        assertEquals(Integer.valueOf(4), unused.total);
        assertEquals("amber above 10%, red above 25%", unused.benchmark);
        // banner 1, promo 0, bluefern hero 1, quote 1, offer list 1
        check(s, Metric.LOW_USE, 5, "none");
        // one identical pair and one near-identical pair: two components each
        check(s, Metric.EXACT_DUPLICATES, 2, "amber");
        check(s, Metric.NEAR_DUPLICATES, 2, "none");
        check(s, Metric.SHARED_NAMES, 1, "none");
        check(s, Metric.TEMPLATES_TOTAL, 5, "none");
        check(s, Metric.TEMPLATES_UNUSED, 1, "none");
        check(s, Metric.STATIC_IN_USE, 1, "red");
        check(s, Metric.NO_TEMPLATE, 1, "none");
        check(s, Metric.FRAGMENTS_TOTAL, 2, "none");
        check(s, Metric.FRAGMENTS_UNUSED, 50, "red");
        check(s, Metric.JSP, 1, "red");
        check(s, Metric.CLASSIC_DIALOGS, 1, "red");
        check(s, Metric.OVERLAYS, 0, "green");
        check(s, Metric.DEPRECATED, 1, "red");
        check(s, Metric.OLD_CORE, 1, "amber");
        // the deprecated type in content is not a missing one
        check(s, Metric.UNRESOLVED_TYPES, 1, "red");
        check(s, Metric.MISSING_TEMPLATES, 1, "red");
        // the draft landing page has a page; the disabled spare page has none
        check(s, Metric.DISABLED_WITH_PAGES, 1, "red");
        check(s, Metric.UNUSED_ALLOWED, 1, "amber");
        check(s, Metric.DEEP_INHERITANCE, 0, "green");
        assertEquals("red above 0", value(s, Metric.STATIC_IN_USE).benchmark);
        assertEquals("amber above 0", value(s, Metric.OLD_CORE).benchmark);
        assertEquals("amber below 80, red below 60", value(s, Metric.QUALITY).benchmark);
        assertEquals("", value(s, Metric.LOW_USE).benchmark);
        assertEquals(Metric.JSP.getAction(), value(s, Metric.JSP).action);
        assertEquals("L", value(s, Metric.JSP).effort);
        assertEquals(SampleResult.READ_AT, s.contentReadAt);
        assertEquals(Arrays.asList("northwind", "bluefern"), s.projects);
    }

    @Test
    void theHealthScoreAveragesGreenAmberAndRedPerAreaAndTheAreasOverall() {
        BusinessSummary s = summary(SampleResult.complete());

        List<String> scores = new ArrayList<String>();
        for (BusinessSummary.AreaScore area : s.areas) {
            scores.add(area.id + "=" + area.score);
        }
        assertEquals(Arrays.asList(
                // quality, amber: 62.2 is 17.8 of the 20 points from the amber to the red limit, 79 - 26 = 53
                "components=53",
                // unused custom, amber at its red limit of 25%
                "usage=50",
                // two components with an identical copy, amber one third of the way to the red limit of 6: 79 - 10
                "duplication=69",
                // static in use red, one beyond the limit: 49 - 8 = 41
                "templates=41",
                // half the fragments unused, 10 points beyond the red limit of 40%: 49 - 25
                "fragments=24",
                // jsp, classic and deprecated red (41 each), overlays green (100), old core amber (74): 59
                "cloud=59",
                // unresolved types, missing templates and draft templates with pages, red (41 each)
                "risk=41",
                // unused allowed amber (74), depth green (100)
                "governance=87"), scores);
        // (53+50+69+41+24+59+41+87)/8 = 53
        assertEquals(Integer.valueOf(53), s.overallScore);
    }

    @Test
    void aMetricPastItsLimitScoresInProportionToHowFarPastItIs() {
        // red: 49 at the limit, half of that five items beyond it, towards 0 far beyond
        assertEquals(41, SummaryCalculator.points(Metric.JSP, 1, "red"));
        assertEquals(24, SummaryCalculator.points(Metric.JSP, 5, "red"));
        assertEquals(2, SummaryCalculator.points(Metric.JSP, 100, "red"));
        // a share is judged in percentage points: 10 beyond the red limit of 40 is the half distance
        assertEquals(24, SummaryCalculator.points(Metric.FRAGMENTS_UNUSED, 50, "red"));
        // a measure where lower is worse: quality 40 is 20 under the red limit of 60
        assertEquals(16, SummaryCalculator.points(Metric.QUALITY, 40, "red"));
        // amber falls from 79 at the amber limit to 50 at the red limit
        assertEquals(79, SummaryCalculator.points(Metric.EXACT_DUPLICATES, 0, "amber"));
        assertEquals(69, SummaryCalculator.points(Metric.EXACT_DUPLICATES, 2, "amber"));
        assertEquals(50, SummaryCalculator.points(Metric.EXACT_DUPLICATES, 6, "amber"));
        // an amber measure with no red limit falls the way a red one does, and stays amber
        assertEquals(74, SummaryCalculator.points(Metric.OLD_CORE, 1, "amber"));
        assertTrue(SummaryCalculator.points(Metric.OLD_CORE, 10000, "amber") >= 50);
        assertEquals(100, SummaryCalculator.points(Metric.JSP, 0, "green"));
        // a colour never reads better than the status of the measure it comes from
        for (int value = 1; value < 200; value++) {
            assertTrue(SummaryCalculator.points(Metric.JSP, value, "red") <= 49);
            assertTrue(SummaryCalculator.points(Metric.FRAGMENTS_UNUSED, 40 + value / 4.0, "red") <= 49);
        }
    }

    @Test
    void healthScoresHaveAColourFromFixedBands() {
        assertEquals("green", SummaryCalculator.health(100));
        assertEquals("green", SummaryCalculator.health(80));
        assertEquals("amber", SummaryCalculator.health(79));
        assertEquals("amber", SummaryCalculator.health(50));
        assertEquals("red", SummaryCalculator.health(49));
        assertEquals("none", SummaryCalculator.health(null));

        BusinessSummary s = summary(SampleResult.complete());

        assertEquals("amber", s.overallStatus);
        assertEquals("amber", s.areas.get(0).status);
        assertEquals("red", s.areas.get(3).status);
    }

    @Test
    void duplicateMetricsCountComponentsAndSayHowManyPairsTheyMake() {
        AuditResult result = SampleResult.complete();
        result.components.duplicates.add(pair(SampleResult.HERO, SampleResult.PROMO, "exact", 100));
        result.components.duplicates.add(pair(SampleResult.TEXT, SampleResult.TEASER, "near", 79));
        result.components.duplicates.add(pair(SampleResult.TEXT, SampleResult.QUOTE, "near", 50));

        BusinessSummary s = summary(result);

        assertEquals(2, s.duplication.identicalPairs);
        assertEquals(3, s.duplication.identicalComponents);
        assertEquals(1, s.duplication.nearPairs);
        assertEquals(2, s.duplication.nearComponents);
        assertEquals(2, s.duplication.similarPairs);
        assertEquals(3, s.duplication.similarComponents);
        // the components lead, the pairs are what they make
        check(s, Metric.EXACT_DUPLICATES, 3, "amber");
        assertEquals(Integer.valueOf(2), value(s, Metric.EXACT_DUPLICATES).pairs);
        // 80% is near-identical, 79% is not
        check(s, Metric.NEAR_DUPLICATES, 2, "none");
        assertEquals(Integer.valueOf(1), value(s, Metric.NEAR_DUPLICATES).pairs);
        assertNull(value(s, Metric.JSP).pairs);
    }

    private static Duplicate pair(String a, String b, String kind, int similarity) {
        Duplicate d = new Duplicate();
        d.componentA = a;
        d.componentB = b;
        d.kind = kind;
        d.similarity = similarity;
        return d;
    }

    @Test
    void aPageStatusFilterDoesNotMakeThingsUnused() {
        AuditResult result = SampleResult.complete();
        result.pageStatus = "live";
        // as the analyse stage leaves a filtered run: lists name live pages only, the counts cover every page
        for (TemplateInfo t : result.templates) {
            t.usedByPages.removeIf(path -> !isLive(result, path));
        }
        for (ComponentUsage u : result.usage) {
            u.pages.removeIf(path -> !isLive(result, path));
        }
        for (FragmentInfo f : result.fragments) {
            f.usedOnPages.clear();
        }
        result.pages.removeIf(page -> !PublishStatus.isLive(page.status));

        BusinessSummary s = summary(result);
        BusinessSummary all = summary(SampleResult.complete());

        for (Metric metric : new Metric[] {Metric.TEMPLATES_UNUSED, Metric.STATIC_IN_USE, Metric.DISABLED_WITH_PAGES,
            Metric.UNUSED_CUSTOM, Metric.LOW_USE, Metric.FRAGMENTS_UNUSED}) {
            assertEquals(value(all, metric).value, value(s, metric).value, 0.0001, metric.getId());
        }
    }

    private static boolean isLive(AuditResult result, String path) {
        for (PageInfo page : result.pages) {
            if (page.path.equals(path)) {
                return PublishStatus.isLive(page.status);
            }
        }
        return false;
    }

    @Test
    void aNotLiveFilterShowsNoLivePagesForTheMostUsedComponents() {
        AuditResult result = SampleResult.complete();
        result.pageStatus = "not-live";

        for (BusinessSummary.TopComponent top : summary(result).topComponents) {
            assertTrue(top.pages > 0);
            assertEquals(0, top.livePages);
        }
    }

    @Test
    void aTemplateFilterLeavesOutWhatOnlyAFullReadCouldSay() {
        AuditResult result = SampleResult.complete();
        result.templateFilter.add(SampleResult.ARTICLE);

        BusinessSummary s = summary(result);

        for (Metric metric : new Metric[] {Metric.UNUSED_CUSTOM, Metric.LOW_USE, Metric.UNUSED_ALLOWED, Metric.NO_TEMPLATE,
            Metric.FRAGMENTS_UNUSED}) {
            assertNull(value(s, metric), metric.getId());
        }
        assertFalse(s.siteMetrics.contains(Metric.NO_TEMPLATE.getId()));
        assertFalse(s.siteMetrics.contains(Metric.FRAGMENTS_UNUSED.getId()));
        assertNotNull(value(s, Metric.TEMPLATES_TOTAL));
    }

    @Test
    void aComponentFilterNeverReportsThatNothingIsMissing() {
        AuditResult result = SampleResult.complete();
        result.componentFilter.add(SampleResult.HERO);
        result.unresolvedTypes.clear();

        BusinessSummary s = summary(result);

        assertNull(value(s, Metric.UNRESOLVED_TYPES));
        assertFalse(s.siteMetrics.contains(Metric.UNRESOLVED_TYPES.getId()));
        assertTrue(s.notes.toString().contains("were not looked for"));
    }

    @Test
    void everyMetricSaysHowItIsCounted() {
        for (Metric metric : Metric.values()) {
            assertTrue(metric.getDefinition().endsWith("."), metric.getId());
        }
    }

    @Test
    void valuesOnAThresholdStayOnTheBetterSide() {
        assertEquals("green", SummaryCalculator.status(10, 10.0, 25.0, false));
        assertEquals("amber", SummaryCalculator.status(25, 10.0, 25.0, false));
        assertEquals("red", SummaryCalculator.status(25.1, 10.0, 25.0, false));
        assertEquals("green", SummaryCalculator.status(80, 80.0, 60.0, true));
        assertEquals("amber", SummaryCalculator.status(60, 80.0, 60.0, true));
        assertEquals("red", SummaryCalculator.status(59.9, 80.0, 60.0, true));
        assertEquals("none", SummaryCalculator.status(1, null, null, false));
    }

    @Test
    void whatTheRunDidNotReadIsLeftOut() {
        AuditResult result = SampleResult.complete();
        result.focus = "template-usage";
        result.componentsRead = false;
        result.components = null;
        result.usageRead = false;
        result.fragmentsRead = false;

        BusinessSummary s = summary(result);

        for (BusinessSummary.Value value : s.metrics) {
            assertTrue(value.area.equals("templates") || value.area.equals("risk"), value.id);
        }
        assertNull(value(s, Metric.UNRESOLVED_TYPES));
        assertNotNull(value(s, Metric.MISSING_TEMPLATES));
        assertTrue(s.topComponents.isEmpty());
        assertTrue(s.projectUse.isEmpty());
        assertFalse(s.siteMetrics.contains(Metric.COMPONENTS_TOTAL.getId()));
        assertTrue(s.siteMetrics.contains(Metric.TEMPLATES_TOTAL.getId()));
    }

    @Test
    void aCodeOnlyRunHasNoContentMetricsAndNoSites() {
        AuditResult result = SampleResult.complete();
        result.focus = "code-health";
        result.contentReadAt = "";
        result.usageRead = false;
        result.templatesRead = false;
        result.fragmentsRead = false;
        result.pages.clear();

        BusinessSummary s = summary(result);

        assertNotNull(value(s, Metric.EXACT_DUPLICATES));
        assertNull(value(s, Metric.UNUSED_CUSTOM));
        assertNull(value(s, Metric.UNUSED_ALLOWED));
        assertNull(value(s, Metric.TEMPLATES_TOTAL));
        assertTrue(s.sites.isEmpty());
        assertTrue(s.siteMetrics.isEmpty());
        assertTrue(s.notes.toString().contains("component code only"));
    }

    @Test
    void unusedComponentsStillOfferedNeedTheTemplatePolicies() {
        AuditResult result = SampleResult.complete();
        result.templatesRead = false;

        BusinessSummary s = summary(result);

        assertNull(value(s, Metric.UNUSED_ALLOWED));
        assertNotNull(value(s, Metric.UNUSED_CUSTOM));
    }

    @Test
    void sharesWithNothingToShareAndOneProjectComparisonsAreLeftOut() {
        AuditResult result = SampleResult.complete();
        result.components.components.removeIf(c -> Classification.CUSTOM.getId().equals(c.classification));
        result.projects.remove("bluefern");
        result.fragments.clear();

        BusinessSummary s = summary(result);

        assertNull(value(s, Metric.UNUSED_CUSTOM));
        assertNull(value(s, Metric.SHARED_NAMES));
        assertNull(value(s, Metric.FRAGMENTS_UNUSED));
        assertNotNull(value(s, Metric.FRAGMENTS_TOTAL));
    }

    @Test
    void theSiteMatrixCountsWhatThePagesOfEachSiteUse() {
        BusinessSummary s = summary(SampleResult.complete());

        assertEquals(2, s.sites.size());
        BusinessSummary.SiteRow fern = s.sites.get(0);
        assertEquals("bluefern", fern.site);
        assertEquals(3, fern.pages);
        assertEquals(1, fern.livePages);
        // page, hero, quote, offer list, teaser, text
        assertEquals(6.0, fern.values.get(Metric.COMPONENTS_TOTAL.getId()).doubleValue());
        assertEquals(1.0, fern.values.get(Metric.TEMPLATES_TOTAL.getId()).doubleValue());
        assertEquals(1.0, fern.values.get(Metric.MISSING_TEMPLATES.getId()).doubleValue());
        assertEquals(0.0, fern.values.get(Metric.UNRESOLVED_TYPES.getId()).doubleValue());
        assertEquals(0.0, fern.values.get(Metric.FRAGMENTS_TOTAL.getId()).doubleValue());
        assertFalse(fern.values.containsKey(Metric.FRAGMENTS_UNUSED.getId()));
        BusinessSummary.SiteRow north = s.sites.get(1);
        assertEquals(6, north.pages);
        assertEquals(4, north.livePages);
        assertEquals(1.0, north.values.get(Metric.STATIC_IN_USE.getId()).doubleValue());
        assertEquals(1.0, north.values.get(Metric.NO_TEMPLATE.getId()).doubleValue());
        assertEquals(1.0, north.values.get(Metric.DISABLED_WITH_PAGES.getId()).doubleValue());
        assertEquals(1.0, north.values.get(Metric.UNRESOLVED_TYPES.getId()).doubleValue());
        assertEquals(50.0, north.values.get(Metric.FRAGMENTS_UNUSED.getId()).doubleValue());
        assertEquals(s.siteMetrics.size(), s.siteLabels.size());
        for (String id : s.siteMetrics) {
            assertNotNull(Metric.fromId(id));
        }
    }

    @Test
    void aFragmentRunCountsNoPagesPerSite() {
        AuditResult result = SampleResult.complete();
        result.focus = "experience-fragments";
        result.componentsRead = false;
        result.components = null;
        result.usageRead = false;
        result.templatesRead = false;

        BusinessSummary s = summary(result);

        assertEquals(1, s.sites.size());
        assertEquals(0, s.sites.get(0).pages);
        assertEquals(2.0, s.sites.get(0).values.get(Metric.FRAGMENTS_TOTAL.getId()).doubleValue());
    }

    @Test
    void theMostUsedComponentsComeFirst() {
        BusinessSummary s = summary(SampleResult.complete());

        assertEquals("Northwind page", s.topComponents.get(0).title);
        assertEquals(9, s.topComponents.get(0).pages);
        assertEquals("Text", s.topComponents.get(1).title);
        assertEquals(4, s.topComponents.get(1).pages);
        // the promo box is on no page
        assertEquals(8, s.topComponents.size());
    }

    @Test
    void useAcrossProjectsCountsPagesOfASiteThatUseAProjectDirectlyOrThroughInheritance() {
        BusinessSummary s = summary(SampleResult.complete());

        List<String> rows = new ArrayList<String>();
        for (BusinessSummary.ProjectUse use : s.projectUse) {
            rows.add(use.ownerProject + ">" + use.usingSite + " " + use.components + " " + use.livePages + "/" + use.notLivePages);
        }
        // northwind on bluefern: page and text directly, teaser directly and through the quote
        assertEquals(Arrays.asList("bluefern>bluefern 3 1/1", "northwind>bluefern 3 1/2", "northwind>northwind 5 4/2"), rows);
    }

    @Test
    void theTrendComparesWithTheEarlierValues() {
        AuditResult before = SampleResult.complete();
        before.contentReadAt = "2026-11-01T10:00:00Z";
        before.components.components.get(4).hasJsp = false;
        before.fragments.remove(0);
        BusinessSummary previous = SummaryCalculator.calculate("run-1", before, null);
        AuditResult now = SampleResult.complete();

        BusinessSummary s = SummaryCalculator.calculate("run-2", now, previous);

        assertEquals("run-1", s.previousRunId);
        assertEquals("2026-11-01T10:00:00Z", s.previousContentReadAt);
        assertEquals("worse", value(s, Metric.JSP).trend);
        assertEquals(Double.valueOf(0), value(s, Metric.JSP).previousValue);
        assertEquals("better", value(s, Metric.FRAGMENTS_UNUSED).trend);
        assertEquals("up", value(s, Metric.FRAGMENTS_TOTAL).trend);
        assertEquals("same", value(s, Metric.OVERLAYS).trend);
        assertTrue(s.notes.toString().contains("1 November 2026"));
    }

    @Test
    void aRisingScoreWhereLowerIsWorseIsBetter() {
        BusinessSummary previous = summary(SampleResult.complete());
        AuditResult now = SampleResult.complete();
        now.components.components.get(4).group = "Northwind - Content";

        BusinessSummary s = SummaryCalculator.calculate("run-3", now, previous);

        assertEquals("better", value(s, Metric.QUALITY).trend);
        assertEquals("down", value(s, Metric.NO_GROUP).trend);
    }

    @Test
    void theSummaryHoldsNoPathsAndNoResourceTypesWhateverTheContentSays() {
        AuditResult result = SampleResult.complete();
        result.components.components.get(0).title = "/apps/northwind/components/content/hero";
        result.components.components.get(1).title = "northwind/components/content/teaser";
        result.components.components.get(2).title = "Text copied from /content/northwind/en/about";
        result.components.components.get(3).title = "core/wcm/components/page/v3/page";
        result.components.components.get(6).title = "Header / Footer";
        result.warnings.add("The folder /content/northwind/en/archive could not be read.");
        result.componentFilter.add(SampleResult.HERO);
        result.templateFilter.add(SampleResult.ARTICLE);

        String json = new Gson().toJson(summary(result)).replace("\\u003d", "=").replace("\\u0027", "'");

        assertFalse(Pattern.compile("/(apps|content|conf|libs)/").matcher(json).find(), json);
        assertFalse(json.contains("components/"), json);
        assertTrue(json.contains("Header / Footer"));
        assertTrue(json.contains("what these numbers cover and leave out"));
    }

    @Test
    void thePageStatusFilterIsStated() {
        AuditResult result = SampleResult.complete();
        result.pageStatus = "live";
        assertTrue(summary(result).notes.contains(
                "Page numbers show published pages only. Whether something is used or unused is judged on all pages read."));
    }
}
