package com.dept.addons.core.audit.mail;

import com.dept.addons.core.audit.summary.BusinessSummary;
import com.dept.addons.core.audit.summary.Dates;
import com.dept.addons.core.audit.summary.Metric;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * The words of the email, as HTML and as plain text: overall and area health, what needs attention and what to do about it,
 * the headline counts, and where to open the audit. It is made from a {@link BusinessSummary} and the project names only.
 * Everything that is not fixed here is passed through the HTML encoder.
 */
final class SummaryMessage {

    /** Most items listed as needing attention; the report has them all. */
    static final int MAX_ITEMS = 10;

    static final String WHERE = "To see the full report, open Tools > DEPT Addons > Component Audit > Reports in AEM Author.";
    private static final String NOTHING = "Nothing needs attention.";
    private static final String[] RANKED = {BusinessSummary.RED, BusinessSummary.AMBER};
    private static final Metric[] COUNTED = {Metric.COMPONENTS_TOTAL, Metric.TEMPLATES_TOTAL, Metric.FRAGMENTS_TOTAL};

    private static final String CELL = "<td style=\"border-bottom:1px solid #e0e0e0;padding:6px 12px 6px 0;vertical-align:top\">";
    private static final String TABLE = "<table cellspacing=\"0\" cellpadding=\"0\" style=\"border-collapse:collapse\">";
    private static final String HEADING = "<h3 style=\"font-size:15px;margin:20px 0 6px 0\">";

    private SummaryMessage() {
    }

    static String subject(List<String> projects) {
        return "Component Audit summary: " + String.join(", ", projects).replaceAll("[\\p{Cntrl}]+", " ");
    }

    /** The items rated red, then those rated amber. */
    static List<BusinessSummary.Value> attention(BusinessSummary summary) {
        List<BusinessSummary.Value> chosen = new ArrayList<BusinessSummary.Value>();
        for (String status : RANKED) {
            for (BusinessSummary.Value value : metrics(summary)) {
                if (status.equals(value.status)) {
                    chosen.add(value);
                }
            }
        }
        return chosen;
    }

    static String text(BusinessSummary summary, List<String> projects) {
        StringBuilder out = new StringBuilder("Component Audit summary\n\nProjects: ").append(String.join(", ", projects));
        if (!isEmpty(summary.contentReadAt)) {
            out.append("\nContent read on: ").append(Dates.words(summary.contentReadAt));
        }
        if (summary.overallScore != null) {
            out.append("\nOverall health: ").append(summary.overallScore).append(" out of 100");
        }
        Map<String, String> areas = areas(summary);
        if (!areas.isEmpty()) {
            out.append("\n\nHealth by area (out of 100)");
            for (Map.Entry<String, String> area : areas.entrySet()) {
                out.append("\n- ").append(area.getKey()).append(": ").append(area.getValue());
            }
        }
        List<BusinessSummary.Value> items = attention(summary);
        out.append("\n\nNeeds attention");
        if (items.isEmpty()) {
            out.append('\n').append(NOTHING);
        }
        for (BusinessSummary.Value item : items.subList(0, Math.min(items.size(), MAX_ITEMS))) {
            out.append("\n- ").append(level(item)).append(": ").append(item.label).append(": ").append(amount(item));
            if (!isEmpty(item.action)) {
                out.append("\n  Action: ").append(item.action);
            }
        }
        if (items.size() > MAX_ITEMS) {
            out.append('\n').append(more(items.size()));
        }
        Map<String, String> counts = counts(summary);
        if (!counts.isEmpty()) {
            out.append("\n\nIn numbers");
            for (Map.Entry<String, String> count : counts.entrySet()) {
                out.append("\n- ").append(count.getKey()).append(": ").append(count.getValue());
            }
        }
        return out.append("\n\n").append(WHERE).append('\n').toString();
    }

    static String html(BusinessSummary summary, List<String> projects, UnaryOperator<String> encode) {
        StringBuilder out = new StringBuilder();
        out.append("<html><body style=\"font-family:Arial,Helvetica,sans-serif;font-size:14px;color:#222222\">")
                .append("<h2 style=\"font-size:20px\">Component Audit summary</h2><p>Projects: <b>")
                .append(safe(String.join(", ", projects), encode)).append("</b>");
        if (!isEmpty(summary.contentReadAt)) {
            out.append("<br>Content read on: ").append(safe(Dates.words(summary.contentReadAt), encode));
        }
        out.append("</p>");
        if (summary.overallScore != null) {
            out.append("<p style=\"font-size:18px\">Overall health: <b>").append(safe(summary.overallScore.toString(), encode))
                    .append("</b> out of 100</p>");
        }
        pairs(out, "Health by area (out of 100)", areas(summary), encode);
        out.append(HEADING).append("Needs attention</h3>");
        items(out, attention(summary), encode);
        pairs(out, "In numbers", counts(summary), encode);
        return out.append("<p style=\"margin-top:20px\">").append(WHERE.replace(">", "&gt;")).append("</p></body></html>").toString();
    }

    private static void items(StringBuilder out, List<BusinessSummary.Value> items, UnaryOperator<String> encode) {
        if (items.isEmpty()) {
            out.append("<p>").append(NOTHING).append("</p>");
            return;
        }
        out.append(TABLE);
        for (BusinessSummary.Value item : items.subList(0, Math.min(items.size(), MAX_ITEMS))) {
            // the colour is chosen from fixed values; the summary never writes into an attribute
            String colour = BusinessSummary.RED.equals(item.status) ? "#f8d7da" : "#fff3cd";
            out.append("<tr><td style=\"border-bottom:1px solid #e0e0e0;padding:6px 10px;vertical-align:top;background:")
                    .append(colour).append("\">").append(level(item)).append("</td><td style=\"border-bottom:1px solid #e0e0e0;")
                    .append("padding:6px 12px;vertical-align:top\"><b>").append(safe(item.label, encode)).append(": ")
                    .append(safe(amount(item), encode)).append("</b>");
            if (!isEmpty(item.action)) {
                out.append("<br>").append(safe(item.action, encode));
            }
            out.append("</td></tr>");
        }
        out.append("</table>");
        if (items.size() > MAX_ITEMS) {
            out.append("<p>").append(more(items.size())).append("</p>");
        }
    }

    private static void pairs(StringBuilder out, String heading, Map<String, String> pairs, UnaryOperator<String> encode) {
        if (pairs.isEmpty()) {
            return;
        }
        out.append(HEADING).append(heading).append("</h3>").append(TABLE);
        for (Map.Entry<String, String> pair : pairs.entrySet()) {
            out.append("<tr>").append(CELL).append(safe(pair.getKey(), encode)).append("</td>").append(CELL).append("<b>")
                    .append(safe(pair.getValue(), encode)).append("</b></td></tr>");
        }
        out.append("</table>");
    }

    /** Area to score, for the areas that have one. */
    private static Map<String, String> areas(BusinessSummary summary) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (summary.areas != null) {
            for (BusinessSummary.AreaScore area : summary.areas) {
                if (area != null && area.score != null) {
                    out.put(area.label, area.score.toString());
                }
            }
        }
        return out;
    }

    /** What the run counted; whatever it did not read is left out. */
    private static Map<String, String> counts(BusinessSummary summary) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        long pages = 0;
        long live = 0;
        if (summary.sites != null) {
            for (BusinessSummary.SiteRow site : summary.sites) {
                if (site != null) {
                    pages += site.pages;
                    live += site.livePages;
                }
            }
        }
        if (pages > 0) {
            out.put("Pages read", Long.toString(pages));
            out.put("Live pages", Long.toString(live));
        }
        for (Metric metric : COUNTED) {
            for (BusinessSummary.Value value : metrics(summary)) {
                if (metric.getId().equals(value.id)) {
                    out.put(value.label, amount(value));
                }
            }
        }
        return out;
    }

    private static List<BusinessSummary.Value> metrics(BusinessSummary summary) {
        List<BusinessSummary.Value> out = new ArrayList<BusinessSummary.Value>();
        if (summary.metrics != null) {
            for (BusinessSummary.Value value : summary.metrics) {
                if (value != null) {
                    out.add(value);
                }
            }
        }
        return out;
    }

    private static String level(BusinessSummary.Value item) {
        return BusinessSummary.RED.equals(item.status) ? "Act now" : "Check";
    }

    private static String more(int all) {
        return "And " + (all - MAX_ITEMS) + " more in the report.";
    }

    /** Such as "7", "12.5%" or "20% (2 of 10)". */
    private static String amount(BusinessSummary.Value value) {
        if (Double.isNaN(value.value) || Double.isInfinite(value.value)) {
            return "";
        }
        String number = BigDecimal.valueOf(value.value).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        // Java 8 leaves zero with its decimal place
        number = "0.0".equals(number) ? "0" : number;
        if (Metric.Unit.PERCENT.getId().equals(value.unit)) {
            number += "%";
        }
        return value.count == null || value.total == null ? number : number + " (" + value.count + " of " + value.total + ")";
    }

    private static String safe(String text, UnaryOperator<String> encode) {
        if (isEmpty(text)) {
            return "";
        }
        String encoded = encode.apply(text);
        return encoded == null ? "" : encoded;
    }

    private static boolean isEmpty(String text) {
        return text == null || text.isEmpty();
    }
}
