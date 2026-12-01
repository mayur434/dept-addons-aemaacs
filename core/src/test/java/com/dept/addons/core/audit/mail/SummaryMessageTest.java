package com.dept.addons.core.audit.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.summary.BusinessSummary;
import com.dept.addons.core.audit.summary.Metric;
import java.util.Arrays;
import java.util.Collections;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class SummaryMessageTest {

    private static BusinessSummary.Value value(String label, String status, double amount) {
        BusinessSummary.Value value = new BusinessSummary.Value();
        value.label = label;
        value.status = status;
        value.unit = "count";
        value.value = amount;
        value.action = "Fix " + label + ".";
        return value;
    }

    private static BusinessSummary full() {
        BusinessSummary summary = new BusinessSummary();
        summary.contentReadAt = "2026-12-01T10:00:00Z";
        summary.overallScore = 72;
        BusinessSummary.AreaScore area = new BusinessSummary.AreaScore();
        area.label = "Cloud readiness";
        area.score = 50;
        summary.areas.add(area);
        BusinessSummary.Value components = value("Components", BusinessSummary.NONE, 40);
        components.id = Metric.COMPONENTS_TOTAL.getId();
        summary.metrics.add(components);
        summary.metrics.add(value("fine", BusinessSummary.GREEN, 0));
        summary.metrics.add(value("so-so", BusinessSummary.AMBER, 3));
        BusinessSummary.Value share = value("bad", BusinessSummary.RED, 30);
        share.unit = "percent";
        share.count = 3;
        share.total = 10;
        summary.metrics.add(share);
        BusinessSummary.SiteRow site = new BusinessSummary.SiteRow();
        site.site = "/content/secret";
        site.pages = 120;
        site.livePages = 80;
        summary.sites.add(site);
        return summary;
    }

    @Test
    void theTextSaysHealthWhatNeedsAttentionTheCountsAndWhereToLook() {
        assertEquals("Component Audit summary\n\n"
                + "Projects: a, b\n"
                + "Content read on: 1 December 2026, 10:00 UTC\n"
                + "Overall health: 72 out of 100\n\n"
                + "Health by area (out of 100)\n- Cloud readiness: 50\n\n"
                + "Needs attention\n- Act now: bad: 30% (3 of 10)\n  Action: Fix bad.\n- Check: so-so: 3\n  Action: Fix so-so.\n\n"
                + "In numbers\n- Pages read: 120\n- Live pages: 80\n- Components: 40\n\n"
                + SummaryMessage.WHERE + "\n", SummaryMessage.text(full(), Arrays.asList("a", "b")));
    }

    @Test
    void theHtmlSaysTheSameAndNamesNoSiteOrPath() {
        String html = SummaryMessage.html(full(), Collections.singletonList("a"), text -> text);
        for (String needed : new String[] {"1 December 2026, 10:00 UTC", "Overall health: <b>72</b>", "Cloud readiness", "Act now",
            "bad: 30% (3 of 10)", "Fix so-so.", "Pages read", "<b>120</b>", "Component Audit &gt; Reports"}) {
            assertTrue(html.contains(needed), needed + " in " + html);
        }
        assertTrue(html.indexOf("Fix bad.") < html.indexOf("Fix so-so."), "the worst come first");
        assertFalse(html.contains("secret") || html.contains("fine") || html.contains("attached"), html);
    }

    @Test
    void everyTextFromTheSummaryAndTheRunGoesThroughTheEncoder() {
        BusinessSummary summary = new BusinessSummary();
        summary.contentReadAt = "<read>";
        BusinessSummary.AreaScore area = new BusinessSummary.AreaScore();
        area.label = "<area>";
        area.score = 7;
        summary.areas.add(area);
        BusinessSummary.Value value = value("<label>", BusinessSummary.RED, 3);
        value.unit = "<unit>";
        value.action = "<action>";
        summary.metrics.add(value);
        // the encoder marks what passed through it, so anything unmarked did not
        String html = SummaryMessage.html(summary, Collections.singletonList("<project>"),
                text -> "[" + text.replace("<", "(").replace(">", ")") + "]");
        for (String raw : new String[] {"<read>", "<area>", "<label>", "<unit>", "<action>", "<project>"}) {
            assertFalse(html.contains(raw), raw);
        }
        assertTrue(html.contains("[(project)]") && html.contains("[(label)]") && html.contains("[(action)]"), html);
        assertTrue(Pattern.compile("<(/?(html|body|h2|h3|p|br|b|table|tr|td))[ >/]").matcher(html).find());
    }

    @Test
    void aLongListOfItemsIsCutAndSaysSo() {
        BusinessSummary summary = new BusinessSummary();
        for (int i = 0; i < SummaryMessage.MAX_ITEMS + 3; i++) {
            summary.metrics.add(value("item" + i + ";", BusinessSummary.AMBER, i));
        }
        for (String body : new String[] {SummaryMessage.text(summary, Collections.singletonList("a")),
            SummaryMessage.html(summary, Collections.singletonList("a"), text -> text)}) {
            assertTrue(body.contains("item9;") && !body.contains("item10;") && body.contains("And 3 more in the report."), body);
        }
    }

    @Test
    void aSummaryWithMissingListsGivesAMessageToo() {
        BusinessSummary summary = new BusinessSummary();
        summary.metrics = null;
        summary.areas = null;
        summary.sites = null;
        summary.contentReadAt = null;
        String html = SummaryMessage.html(summary, Collections.singletonList("a"), text -> text);
        assertTrue(html.contains("Nothing needs attention.") && !html.contains("Overall health") && !html.contains("In numbers"), html);
        assertTrue(SummaryMessage.text(summary, Collections.singletonList("a")).contains("Nothing needs attention."));
        assertEquals("Component Audit summary: a b", SummaryMessage.subject(Collections.singletonList("a\r\nb")));
    }
}
