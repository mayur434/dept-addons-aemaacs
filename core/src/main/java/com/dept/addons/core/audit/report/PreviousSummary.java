package com.dept.addons.core.audit.report;

import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.summary.BusinessSummary;
import com.dept.addons.core.audit.summary.Dates;
import java.io.IOException;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The summary the trend of a run compares with. A kept run is comparable when it succeeded, covered the same projects, read
 * everything this run read, and was asked with the same folders and filters, so that a difference in a number comes from
 * the content and not from the question. For a run that reads content, "usage" counts nodes of templates and Experience
 * Fragments too, so the earlier run must have read exactly the same kinds of content. Of the comparable runs, the one with
 * the newest content older than this run's is taken; for a run that reads no content, the newest run created before it.
 * A derived run is never compared with the data it was made from.
 */
final class PreviousSummary {

    private static final Logger LOG = LoggerFactory.getLogger(PreviousSummary.class);

    private PreviousSummary() {
    }

    /**
     * @param contentReadAt when the content of this run was read; "" when it read none
     * @return the summary to compare with, or null
     */
    static BusinessSummary find(ResourceResolver resolver, String runId, AuditRequest request, String contentReadAt) {
        AuditRun current = RunStore.find(resolver, runId);
        if (current == null || current.getCreatedAt() == null) {
            return null;
        }
        Instant read = Dates.parse(contentReadAt);
        BusinessSummary best = null;
        Instant bestRead = null;
        boolean older = false;
        // newest first: the runs after the current one in this list were created before it
        for (AuditRun run : RunStore.list(resolver)) {
            if (run.getId().equals(runId)) {
                older = true;
                continue;
            }
            // by content age a run created later can still hold older content (it reused a kept result)
            if (run.getState() != RunState.SUCCEEDED || run.getDeleteRequestedBy() != null || read == null && !older
                    || sameData(current, run, read) || !comparable(request, run)) {
                continue;
            }
            BusinessSummary summary = stored(resolver, run.getId());
            if (summary == null) {
                continue;
            }
            if (read == null) {
                return summary;
            }
            Instant then = Dates.parse(summary.contentReadAt);
            if (then != null && then.isBefore(read) && (bestRead == null || then.isAfter(bestRead))) {
                best = summary;
                bestRead = then;
            }
        }
        return best;
    }

    /** Whether comparing a derived run with {@code other} would compare data with itself, or with newer data. */
    private static boolean sameData(AuditRun current, AuditRun other, Instant read) {
        String source = current.getBasedOnRunId();
        if (source == null) {
            return false;
        }
        if (source.equals(other.getId()) || source.equals(other.getBasedOnRunId())) {
            return true;
        }
        Instant data = current.getBasedOnReadAt();
        return read == null && data != null && !other.getCreatedAt().isBefore(data);
    }

    private static boolean comparable(AuditRequest request, AuditRun run) {
        AuditRequest other;
        try {
            other = run.getRequest(AuditLimits.DEFAULTS);
        } catch (IllegalArgumentException e) {
            LOG.debug("Audit run {} cannot be compared with: its request cannot be read", run.getId(), e);
            return false;
        }
        return covers(other, request);
    }

    /** Whether {@code earlier} read all that {@code now} reads, of the same projects, folders and filters. */
    static boolean covers(AuditRequest earlier, AuditRequest now) {
        if (!same(earlier.getProjects(), now.getProjects())) {
            return false;
        }
        List<AuditStage> needed = now.plan();
        if (!earlier.plan().containsAll(needed)
                || now.getFocus().fingerprintsComponents() && !earlier.getFocus().fingerprintsComponents()) {
            return false;
        }
        if (now.getFocus().readsContent()) {
            for (AuditStage content : new AuditStage[] {AuditStage.USAGE, AuditStage.TEMPLATES, AuditStage.FRAGMENTS}) {
                if (needed.contains(content) != earlier.plan().contains(content)) {
                    return false;
                }
            }
        }
        if (!same(earlier.getComponents(), now.getComponents()) || !same(earlier.getComponentGroups(), now.getComponentGroups())
                || !same(earlier.getTemplates(), now.getTemplates())) {
            return false;
        }
        if (now.getFocus().readsContent() && (earlier.getPageStatus() != now.getPageStatus()
                || !same(earlier.getContentRoots(), now.getContentRoots())
                || !same(earlier.getLeaveOutFolders(), now.getLeaveOutFolders())
                || !same(earlier.getSampleFolders(), now.getSampleFolders()))) {
            return false;
        }
        return !needed.contains(AuditStage.FRAGMENTS)
                || same(earlier.getExperienceFragmentRoots(), now.getExperienceFragmentRoots());
    }

    private static boolean same(List<String> a, List<String> b) {
        return new HashSet<String>(a).equals(new HashSet<String>(b));
    }

    private static BusinessSummary stored(ResourceResolver resolver, String runId) {
        try {
            BusinessSummary summary = RunFiles.read(resolver, runId, BusinessSummary.FILE, BusinessSummary.class);
            return summary == null || summary.version != BusinessSummary.VERSION || summary.metrics == null ? null : summary;
        } catch (IOException | RuntimeException e) {
            // a damaged file of an earlier run must not fail this one
            LOG.warn("The summary of audit run {} cannot be read; there is no trend against it", runId, e);
            return null;
        }
    }
}
