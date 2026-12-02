package com.dept.addons.core.audit.web;

import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.summary.BusinessSummary;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What the Reports tab shows about stored runs, for one reader. Everything is read from what a run stored; nothing is worked
 * out again. A reader who is not a technical one gets no repository path, no resource type and no file: fields that hold them
 * are left out, and a text that could name one is replaced.
 */
final class RunViews {

    private static final Logger LOG = LoggerFactory.getLogger(RunViews.class);
    /** The workbook of a run, or the ZIP of CSV files where no workbook could be written. */
    private static final Pattern WORKBOOK = Pattern.compile("Component-Audit[A-Za-z0-9._-]*\\.(xlsx|zip)");
    /** The full report of a run made before there was one workbook per run. */
    private static final Pattern EARLIER = Pattern.compile("Technical-Audit[A-Za-z0-9._-]*\\.(xlsx|zip)");

    private final ResourceResolver service;
    private final Access access;

    /**
     * @param service the audit service resolver
     * @param access  of the person who asks
     */
    RunViews(ResourceResolver service, Access access) {
        this.service = service;
        this.access = access;
    }

    /** One run as the list shows it. */
    Map<String, Object> summaryLine(AuditRun run) {
        Map<String, Object> out = Responses.body();
        out.put("id", run.getId());
        out.put("state", run.getState().name());
        out.put("requestedBy", run.getRequestedBy());
        out.put("repeating", run.getRepeating());
        out.put("scheduledFor", Responses.iso(run.getScheduledFor()));
        out.put("deleteRequestedBy", run.getDeleteRequestedBy());
        out.put("stopRequestedBy", run.getStopRequestedBy());
        request(run, out);
        out.put("createdAt", Responses.iso(run.getCreatedAt()));
        out.put("startedAt", Responses.iso(run.getStartedAt()));
        out.put("finishedAt", Responses.iso(run.getFinishedAt()));
        if (run.getStartedAt() != null && run.getFinishedAt() != null) {
            out.put("durationSeconds", Long.valueOf(Duration.between(run.getStartedAt(), run.getFinishedAt()).getSeconds()));
        }
        out.put("nextAllowedAt", Responses.iso(run.getNextAllowedAt()));
        out.put("message", forReader(run.getMessage(), reason(run.getState())));
        out.put("steps", steps(run));
        out.put("counts", run.getCounts());
        out.put("notifications", Integer.valueOf(run.getNotificationIds() == null ? 0 : run.getNotificationIds().size()));
        out.put("notificationProblem", forReader(run.getNotificationProblem(), "The Inbox notification could not be sent."));
        if (run.getEmailState() != null) {
            Map<String, Object> email = Responses.body();
            email.put("state", run.getEmailState().name());
            email.put("message", forReader(run.getEmailMessage(), "The summary was not emailed."));
            email.put("recipients", Integer.valueOf(run.getEmailRecipientCount()));
            email.put("at", Responses.iso(run.getEmailAt()));
            out.put("email", email);
        }
        out.put("files", files(run.getId()));
        return out;
    }

    /** One run with what it read and its summary. */
    Map<String, Object> detail(AuditRun run) {
        Map<String, Object> out = summaryLine(run);
        if (run.getState() == RunState.SUCCEEDED) {
            out.put("volume", run.getVolume());
        }
        BusinessSummary summary = businessSummary(run.getId());
        if (summary != null) {
            out.put("summary", summary);
        }
        return out;
    }

    /** The projects of a run and, for technical readers, its folders. */
    private void request(AuditRun run, Map<String, Object> out) {
        try {
            AuditRequest request = run.getRequest(AuditLimits.DEFAULTS);
            out.put("projects", request.getProjects());
            if (access.technical()) {
                out.put("contentRoots", request.getContentRoots());
                out.put("experienceFragmentRoots", request.getExperienceFragmentRoots());
                out.put("leaveOutFolders", request.getLeaveOutFolders());
                out.put("sampleFolders", request.getSampleFolders());
            }
        } catch (IllegalArgumentException e) {
            LOG.warn("The record of audit run {} holds a request that is no longer valid", run.getId(), e);
        }
    }

    /**
     * The steps in order, each with its state: done (with the time it ended), current, failed or stopped (where the run
     * ended), pending or not-run. A step this version has no name for is kept: it is whatever the record says.
     */
    private List<Object> steps(AuditRun run) {
        Map<String, Long> done = new LinkedHashMap<String, Long>();
        for (String entry : run.getStageLog()) {
            int at = entry.indexOf('@');
            if (at > 0 && entry.substring(at + 1).matches("\\d{1,18}")) {
                done.put(entry.substring(0, at), Long.valueOf(entry.substring(at + 1)));
            }
        }
        Resource record = service.getResource(RunStore.ROOT + "/" + run.getId());
        String expected = record == null ? null : record.getValueMap().get("stage", String.class);
        List<String> ids = new ArrayList<String>();
        try {
            // a derived run has its own short plan: it reads nothing
            for (AuditStage stage : run.getPlan(run.getRequest(AuditLimits.DEFAULTS))) {
                ids.add(stage.getId());
            }
        } catch (IllegalArgumentException e) {
            LOG.debug("Audit run {} has no plan", run.getId(), e);
        }
        int after = 0;
        for (String id : done.keySet()) {
            if (ids.contains(id)) {
                after = ids.indexOf(id) + 1;
            } else {
                ids.add(after++, id);
            }
        }
        if (expected != null && !ids.contains(expected)) {
            ids.add(after, expected);
        }
        boolean finished = run.getState().isFinished();
        List<Object> out = new ArrayList<Object>();
        for (String id : ids) {
            Map<String, Object> step = Responses.body();
            step.put("id", id);
            String state;
            if (done.containsKey(id)) {
                state = "done";
                step.put("at", Responses.iso(Instant.ofEpochMilli(done.get(id).longValue())));
            } else if (id.equals(expected) && run.getState() == RunState.RUNNING) {
                state = "current";
            } else if (id.equals(expected) && run.getState() == RunState.FAILED) {
                state = "failed";
            } else if (id.equals(expected) && run.getState() == RunState.STOPPED) {
                state = "stopped";
            } else if (id.equals(expected) && run.getState() == RunState.REJECTED) {
                state = "refused";
            } else {
                state = finished ? "not-run" : "pending";
            }
            step.put("state", state);
            out.add(step);
        }
        return out;
    }

    /**
     * The file this reader may download (audit administrators and developers); Sling's own GET serves it, within the
     * repository's permissions.
     */
    private List<Object> files(String runId) {
        Resource record = access.technical() ? service.getResource(RunStore.ROOT + "/" + runId) : null;
        if (record == null) {
            return new ArrayList<Object>();
        }
        List<Object> found = files(record, WORKBOOK);
        return found.isEmpty() ? files(record, EARLIER) : found;
    }

    private static List<Object> files(Resource record, Pattern wanted) {
        List<Object> out = new ArrayList<Object>();
        for (Resource child : record.getChildren()) {
            String name = child.getName();
            if (!wanted.matcher(name).matches()) {
                continue;
            }
            Map<String, Object> file = Responses.body();
            file.put("name", name);
            file.put("format", name.endsWith(".zip") ? "CSV files in a ZIP" : "Excel");
            file.put("href", child.getPath().substring(0, child.getPath().lastIndexOf('/')) + "/" + name);
            out.add(file);
        }
        return out;
    }

    private BusinessSummary businessSummary(String runId) {
        try {
            BusinessSummary summary = RunFiles.read(service, runId, BusinessSummary.FILE, BusinessSummary.class);
            return summary == null || summary.version != BusinessSummary.VERSION || summary.metrics == null ? null : summary;
        } catch (IOException | RuntimeException e) {
            LOG.warn("Audit run {}: its summary cannot be read", runId, e);
            return null;
        }
    }

    /** The text, unless this reader may not see paths or resource types and it could hold one. */
    private String forReader(String text, String instead) {
        if (text == null || access.technical() || (text.indexOf('/') < 0 && text.indexOf('\\') < 0)) {
            return text;
        }
        return instead;
    }

    private static String reason(RunState state) {
        String more = " An audit administrator or your technical team can see why.";
        switch (state) {
            case REJECTED:
                return "Not started." + more;
            case FAILED:
                return "Failed." + more;
            case STOPPED:
                return "Stopped.";
            default:
                return "";
        }
    }
}
