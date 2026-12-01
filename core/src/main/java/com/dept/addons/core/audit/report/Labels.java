package com.dept.addons.core.audit.report;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.PageStatusFilter;
import com.dept.addons.core.audit.component.Classification;
import com.dept.addons.core.audit.result.PublishStatus;
import com.dept.addons.core.audit.result.TemplateInfo;
import com.dept.addons.core.audit.summary.BusinessSummary;
import com.dept.addons.core.audit.summary.Dates;
import com.dept.addons.core.audit.summary.SummaryCalculator;

/** The words of the reports for stored ids. */
final class Labels {

    private Labels() {
    }

    /** The sentence every report carries about the age of its content. */
    static String contentRead(String contentReadAt) {
        return contentReadAt == null || contentReadAt.isEmpty()
                ? "Content read on: no content was read (component code only)"
                : "Content read on " + Dates.words(contentReadAt);
    }

    static String focus(String id) {
        for (AuditFocus focus : AuditFocus.values()) {
            if (focus.getId().equals(id)) {
                return focus.getLabel();
            }
        }
        return id;
    }

    static String pageStatus(String id) {
        if (PageStatusFilter.LIVE.getId().equals(id)) {
            return "Live pages only";
        }
        return PageStatusFilter.NOT_LIVE.getId().equals(id) ? "Pages that are not live only" : "All pages";
    }

    static String published(String id) {
        if (PublishStatus.LIVE.getId().equals(id)) {
            return "Live";
        }
        if (PublishStatus.LIVE_CHANGED.getId().equals(id)) {
            return "Live, changed since publishing";
        }
        return PublishStatus.NOT_LIVE.getId().equals(id) ? "Not live" : id;
    }

    static String classification(String id) {
        if (Classification.OOTB.getId().equals(id)) {
            return "Overlay of an AEM component";
        }
        if (Classification.PROXIED.getId().equals(id)) {
            return "AEM proxy";
        }
        if (Classification.PROXIED_CUSTOMIZED.getId().equals(id)) {
            return "AEM proxy, customised";
        }
        return Classification.CUSTOM.getId().equals(id) ? "Custom" : id;
    }

    static String templateKind(String kind) {
        return TemplateInfo.STATIC.equals(kind) ? "Static (old)" : "Editable";
    }

    static String templateStatus(String status) {
        if ("enabled".equals(status)) {
            return "Enabled";
        }
        if ("draft".equals(status)) {
            return "Draft";
        }
        if ("disabled".equals(status)) {
            return "Disabled";
        }
        // a static template has no status, and an editable one may say nothing
        return "n/a".equals(status) ? "Not applicable" : status == null || status.isEmpty() ? "Not stated" : status;
    }

    static String yesNo(boolean value) {
        return value ? "Yes" : "No";
    }

    /** The word of a metric's rating. */
    static String rating(String status) {
        if (BusinessSummary.RED.equals(status)) {
            return "Red";
        }
        if (BusinessSummary.AMBER.equals(status)) {
            return "Amber";
        }
        return BusinessSummary.GREEN.equals(status) ? "Green" : "For information";
    }

    /** The word of a health score. */
    static String health(String status) {
        if (BusinessSummary.GREEN.equals(status)) {
            return "Good";
        }
        if (BusinessSummary.AMBER.equals(status)) {
            return "Needs attention";
        }
        return BusinessSummary.RED.equals(status) ? "At risk" : "Not scored";
    }

    static String healthBands() {
        return "Good: " + SummaryCalculator.GOOD_SCORE + " or more. Needs attention: " + SummaryCalculator.FAIR_SCORE + " to "
                + (SummaryCalculator.GOOD_SCORE - 1) + ". At risk: below " + SummaryCalculator.FAIR_SCORE + ".";
    }

    static Look look(String status) {
        if (BusinessSummary.RED.equals(status)) {
            return Look.RED;
        }
        if (BusinessSummary.AMBER.equals(status)) {
            return Look.AMBER;
        }
        return BusinessSummary.GREEN.equals(status) ? Look.GREEN : Look.NEUTRAL;
    }

    /** "1 page", "2 pages"; thousands are separated. */
    static String count(long number, String one) {
        return count(number, one, one + "s");
    }

    static String count(long number, String one, String many) {
        return String.format(java.util.Locale.ROOT, "%,d", Long.valueOf(number)) + " " + (number == 1 ? one : many);
    }
}
