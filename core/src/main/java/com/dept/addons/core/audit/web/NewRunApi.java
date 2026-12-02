package com.dept.addons.core.audit.web;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditPause;
import com.dept.addons.core.audit.AuditPreflight;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.audit.ScheduleWindow;
import com.dept.addons.core.audit.job.StageQueues;
import com.dept.addons.core.audit.notify.InboxNotifier;
import com.dept.addons.core.audit.notify.WorkflowFailureAlert;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StagePipeline;
import com.dept.addons.core.common.repository.ComponentFolder;
import com.dept.addons.core.common.repository.ProjectFolders;
import com.dept.addons.core.common.validation.ProjectNames;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.sling.api.SlingHttpServletRequest;
import org.apache.sling.api.SlingHttpServletResponse;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.event.jobs.JobManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The "Run audit" tab: what can be chosen, whether the choices may run, what to say under each field and which folders to
 * suggest, the latest report of the same choices, and the start itself. Every run reads the content and makes the one full
 * report: the person chooses projects, folders and the time, nothing else. A start only stores a run and queues its first
 * step.
 */
final class NewRunApi {

    private static final Logger LOG = LoggerFactory.getLogger(NewRunApi.class);
    private static final Duration QUARTER = Duration.ofMinutes(15);
    static final String NO_REUSE = "Earlier results cannot be reused: every run reads the content again. Open the earlier report "
            + "in Reports, or start a new run.";

    private final JobManager jobManager;
    private final RunCap cap;
    private final Duration staleAfter;
    private final ScheduleWindow window;

    NewRunApi(JobManager jobManager, RunCap cap, AuditRuntime runtime, ScheduleWindow window) {
        this.jobManager = jobManager;
        this.cap = cap;
        this.staleAfter = runtime.staleAfter();
        this.window = window;
    }

    /** What the console offers. Projects and folders are read as the caller. */
    static Map<String, Object> choices(ResourceResolver caller) {
        Map<String, Object> body = Responses.body();
        body.put("enabled", Boolean.TRUE);
        body.put("maxProjects", Integer.valueOf(AuditLimits.MAX_PROJECTS));
        body.put("maxFolders", Integer.valueOf(AuditLimits.DEFAULTS.folders));
        body.put("maxComponents", Integer.valueOf(AuditLimits.DEFAULTS.components));
        List<Object> projects = new ArrayList<Object>();
        for (String name : ProjectFolders.names(caller)) {
            Map<String, Object> one = Responses.body();
            one.put("name", name);
            one.put("contentFolder", existing(caller, "/content/" + name));
            one.put("experienceFragmentFolder", existing(caller, "/content/experience-fragments/" + name));
            one.put("components", Integer.valueOf(ComponentFolder.count(caller.getResource("/apps/" + name + "/components"),
                    AuditLimits.DEFAULTS.components)));
            projects.add(one);
        }
        body.put("projects", projects);
        return body;
    }

    private static String existing(ResourceResolver caller, String path) {
        return caller.getResource(path) == null ? null : path;
    }

    /** The caller's request and everything wrong with it. */
    private static final class Parsed {
        AuditRequest.Builder builder;
        List<ValidationIssue> issues;
        boolean schedule;
        /** When a scheduled run is due; null for "run now" or when the date and time are not usable. */
        Instant scheduledFor;
        /** What the console shows under each folder; empty when no folder applies. */
        List<FolderAdvisor.Check> folders = new ArrayList<FolderAdvisor.Check>();
        /** The folder each problem of one folder is about. */
        final Map<ValidationIssue, String> paths = new IdentityHashMap<ValidationIssue, String>();

        void add(String field, String code, String message) {
            List<ValidationIssue> all = new ArrayList<ValidationIssue>(issues);
            all.add(new ValidationIssue(field, code, message));
            issues = all;
        }
    }

    private Parsed parse(SlingHttpServletRequest request, Instant now) {
        Parsed parsed = parseChoices(request);
        checkFolders(request, parsed);
        parsed.schedule = "schedule".equals(request.getParameter("when"));
        if (parsed.schedule) {
            checkTime(request, parsed, now);
        }
        return parsed;
    }

    private void checkTime(SlingHttpServletRequest request, Parsed parsed, Instant now) {
        LocalDate date = null;
        LocalTime time = null;
        try {
            date = LocalDate.parse(String.valueOf(request.getParameter("scheduledDate")));
        } catch (DateTimeParseException e) {
            parsed.add("scheduledDate", "required", "Choose the date to start.");
        }
        try {
            time = LocalTime.parse(String.valueOf(request.getParameter("scheduledTime")));
        } catch (DateTimeParseException e) {
            parsed.add("scheduledTime", "required", "Choose the time to start.");
        }
        if (date == null || time == null) {
            return;
        }
        parsed.scheduledFor = window.at(date, time);
        String problem = window.problem(parsed.scheduledFor, now);
        if (problem != null) {
            parsed.scheduledFor = null;
            parsed.add("scheduledFor", "invalid", problem);
        }
    }

    /**
     * Looks at each folder on its own and puts what is wrong with one into the problems, in place of the same problems
     * without the folder they are about. The words stay those of the request's rules.
     */
    private static void checkFolders(SlingHttpServletRequest request, Parsed parsed) {
        ResourceResolver caller = request.getResourceResolver();
        FolderAdvisor advisor = new FolderAdvisor(caller, chosenProjects(request));
        List<String> known = ProjectFolders.names(caller);
        parsed.folders.addAll(advisor.check(FolderAdvisor.CONTENT, folders(request, "contentRoot"), known));
        parsed.folders.addAll(advisor.check(FolderAdvisor.FRAGMENTS, folders(request, "experienceFragmentRoot"), known));
        parsed.folders.addAll(advisor.checkSkipped(FolderAdvisor.LEAVE_OUT, folders(request, "leaveOutFolder"), parsed.issues));
        parsed.folders.addAll(advisor.checkSkipped(FolderAdvisor.SAMPLE, folders(request, "sampleFolder"), parsed.issues));
        List<ValidationIssue> issues = new ArrayList<ValidationIssue>();
        Set<String> replaced = new LinkedHashSet<String>();
        for (FolderAdvisor.Check check : parsed.folders) {
            if (FolderAdvisor.ERROR.equals(check.state)) {
                replaced.add(check.field);
            }
        }
        for (ValidationIssue issue : parsed.issues) {
            boolean ofOneFolder = "invalid".equals(issue.code) || "overlap".equals(issue.code) || "not-found".equals(issue.code);
            if (!(ofOneFolder && replaced.contains(issue.field))) {
                issues.add(issue);
            }
        }
        for (FolderAdvisor.Check check : parsed.folders) {
            if (FolderAdvisor.ERROR.equals(check.state)) {
                ValidationIssue issue = new ValidationIssue(check.field, check.code, check.message);
                issues.add(issue);
                parsed.paths.put(issue, check.path);
            }
        }
        parsed.issues = issues;
    }

    /** The folders of one list, no more than are worth looking at. */
    private static List<String> folders(SlingHttpServletRequest request, String name) {
        List<String> folders = new ArrayList<String>();
        for (String value : Responses.values(request, name)) {
            if (folders.size() <= AuditLimits.DEFAULTS.folders) {
                folders.add(value);
            }
        }
        return folders;
    }

    private static List<String> chosenProjects(SlingHttpServletRequest request) {
        Set<String> chosen = new LinkedHashSet<String>();
        for (String name : Responses.values(request, "project")) {
            if (chosen.size() < AuditLimits.MAX_PROJECTS && ProjectNames.isValid(name)) {
                chosen.add(name);
            }
        }
        return new ArrayList<String>(chosen);
    }

    /** For each chosen project without a folder of its own name, where its pages or fragments may live. */
    private static List<Object> missing(SlingHttpServletRequest request) {
        List<Object> out = new ArrayList<Object>();
        ResourceResolver caller = request.getResourceResolver();
        List<String> known = ProjectFolders.names(caller);
        List<String> chosen = chosenProjects(request);
        FolderAdvisor advisor = new FolderAdvisor(caller, chosen);
        for (String project : chosen) {
            if (!known.contains(project)) {
                continue;
            }
            if (caller.getResource("/content/" + project) == null) {
                out.add(missing(advisor, FolderAdvisor.CONTENT, project, known, "No folder /content/" + project + "."));
            }
            if (caller.getResource(FolderAdvisor.XF_ROOT + "/" + project) == null) {
                out.add(missing(advisor, FolderAdvisor.FRAGMENTS, project, known,
                        "No fragment folder " + FolderAdvisor.XF_ROOT + "/" + project + "."));
            }
        }
        return out;
    }

    private static Map<String, Object> missing(FolderAdvisor advisor, String field, String project, List<String> known,
            String message) {
        Map<String, Object> one = Responses.body();
        one.put("project", project);
        one.put("field", field);
        one.put("message", message);
        one.put("suggestions", FolderAdvisor.maps(advisor.whereMayLive(field, project, known)));
        return one;
    }

    /** The problems, each with the folder it is about where it is about one. */
    private static List<Object> issues(Parsed parsed) {
        List<Object> out = new ArrayList<Object>();
        for (ValidationIssue issue : parsed.issues) {
            Map<String, Object> one = Responses.body();
            one.put("field", issue.field);
            one.put("code", issue.code);
            one.put("message", issue.message);
            if (parsed.paths.containsKey(issue)) {
                one.put("path", parsed.paths.get(issue));
            }
            out.add(one);
        }
        return out;
    }

    /**
     * The first quarter of an hour at which a scheduled run may start and the run limit leaves room for it; null when there is
     * none in the days that can be chosen.
     */
    Map<String, Object> nextSlot(ResourceResolver service, Instant now) {
        Instant last = now.plus(Duration.ofDays(ScheduleWindow.DAYS_AHEAD));
        Instant when = quarter(now.plus(ScheduleWindow.SOONEST).plusSeconds(60));
        int asked = 0;
        while (!when.isAfter(last)) {
            if (!window.allows(when)) {
                when = when.plus(QUARTER);
                continue;
            }
            AuditGate.State then = AuditGate.state(service, cap, staleAfter, when);
            if (then.runsLeft > 0) {
                Map<String, Object> slot = Responses.body();
                ZonedDateTime local = when.atZone(window.getZone());
                slot.put("date", local.toLocalDate().toString());
                slot.put("time", String.format(Locale.ENGLISH, "%02d:%02d", Integer.valueOf(local.getHour()),
                        Integer.valueOf(local.getMinute())));
                slot.put("label", window.format(when));
                return slot;
            }
            if (then.nextAllowedAt == null || ++asked > RunCap.MAX_RUNS) {
                break;
            }
            Instant later = quarter(then.nextAllowedAt);
            when = later.isAfter(when) ? later : when.plus(QUARTER);
        }
        return null;
    }

    private static Instant quarter(Instant when) {
        long step = QUARTER.getSeconds();
        return Instant.ofEpochSecond((when.getEpochSecond() + step - 1) / step * step);
    }

    /** The full audit of the chosen projects and folders; Experience Fragments are part of it when a folder of them is given. */
    private static Parsed parseChoices(SlingHttpServletRequest request) {
        Parsed parsed = new Parsed();
        ResourceResolver caller = request.getResourceResolver();
        AuditRequest.Builder builder = AuditRequest.builder(AuditFocus.COMPLETE, caller.getUserID())
                .includeExperienceFragments(givesFragments(request));
        for (String value : Responses.values(request, "project")) {
            builder.project(value);
        }
        for (String value : Responses.values(request, "contentRoot")) {
            builder.contentRoot(value);
        }
        for (String value : Responses.values(request, "experienceFragmentRoot")) {
            builder.experienceFragmentRoot(value);
        }
        for (String value : Responses.values(request, "leaveOutFolder")) {
            builder.leaveOutFolder(value);
        }
        for (String value : Responses.values(request, "sampleFolder")) {
            builder.sampleFolder(value);
        }
        parsed.builder = builder;
        parsed.issues = new ArrayList<ValidationIssue>(builder.validate(AuditLimits.DEFAULTS));
        if (parsed.issues.isEmpty()) {
            // as the caller: nobody learns about folders they cannot read
            parsed.issues = AuditPreflight.check(caller, builder.build(AuditLimits.DEFAULTS), AuditLimits.DEFAULTS);
        }
        return parsed;
    }

    private static boolean givesFragments(SlingHttpServletRequest request) {
        return Responses.values(request, "experienceFragmentRoot").length > 0;
    }

    /** Why a run may not start or be scheduled. */
    private static final class Blocker {
        final int status;
        /** A stable word the console offers a way out for: storage, paused, busy, limit, scheduled or same. */
        final String code;
        final String message;
        final Instant nextAllowedAt;
        final String activeRunId;

        Blocker(int status, String code, String message, Instant nextAllowedAt) {
            this(status, code, message, nextAllowedAt, null);
        }

        Blocker(int status, String code, String message, Instant nextAllowedAt, String activeRunId) {
            this.status = status;
            this.code = code;
            this.message = message;
            this.nextAllowedAt = nextAllowedAt;
            this.activeRunId = activeRunId;
        }
    }

    /** What stops every kind of start: no storage, or audits are paused. */
    private Blocker unavailable(ResourceResolver service, AuditGate.State gate) {
        if (!gate.available) {
            return new Blocker(503, "storage", "The audit's storage is not ready. Ask an administrator to check the server log.", null);
        }
        if (AuditPause.read(service).paused) {
            return new Blocker(409, "paused", "Audits are paused after repeated failures. Resume them to start a run.", null);
        }
        return null;
    }

    /** One run at a time. */
    private Blocker busy(ResourceResolver service, AuditGate.State gate, Instant now) {
        return gate.activeRunId != null || hasUnfinishedRun(service, now)
                ? new Blocker(409, "busy", "An audit is already queued or running.", null, gate.activeRunId) : null;
    }

    private static Blocker sameQuestion(ResourceResolver service, AuditRequest audit) {
        List<AuditRun> same = RunStore.activeAsking(service, audit);
        if (same.isEmpty()) {
            return null;
        }
        String active = same.get(0).getId();
        return new Blocker(409, "same", "A run for the same projects and folders is already queued or running (run " + active
                + "). Its report will appear in Reports.", null, active);
    }

    /**
     * Why no new analysis may start now, or be scheduled for the given moment, whatever it asks for. A scheduled run does not
     * wait for the runs of today, but there is only ever one of them, and the limit must leave room for it at its time.
     */
    private Blocker blocker(ResourceResolver service, Instant now, Instant scheduledFor, boolean schedule) {
        AuditGate.State gate = AuditGate.state(service, cap, staleAfter, now);
        Blocker blocker = unavailable(service, gate);
        if (blocker != null) {
            return blocker;
        }
        if (!schedule) {
            blocker = busy(service, gate, now);
            if (blocker != null) {
                return blocker;
            }
            return gate.runsLeft == 0 ? new Blocker(429, "limit", "The limit of " + cap.describe() + " is reached.", gate.nextAllowedAt) : null;
        }
        AuditRun waiting = RunStore.findScheduled(service);
        if (waiting != null && waiting.getScheduledFor() != null) {
            return alreadyScheduled(waiting);
        }
        if (scheduledFor != null) {
            AuditGate.State then = AuditGate.state(service, cap, staleAfter, scheduledFor);
            if (then.runsLeft == 0) {
                return new Blocker(429, "limit", "The limit of " + cap.describe() + " is already used up at that time.",
                        then.nextAllowedAt);
            }
        }
        return null;
    }

    private Blocker alreadyScheduled(AuditRun waiting) {
        String when = waiting == null || waiting.getScheduledFor() == null ? ""
                : " for " + window.format(waiting.getScheduledFor());
        return new Blocker(409, "scheduled", "An audit is already scheduled" + when + ". Cancel it first.", null);
    }

    void validate(SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service) throws IOException {
        Instant now = Instant.now();
        Parsed parsed = parse(request, now);
        boolean valid = parsed.issues.isEmpty();
        // an earlier report of these choices is worth showing even while the time of a scheduled run is not yet right
        boolean choicesValid = onlyTheTimeIsWrong(parsed.issues);
        AuditRequest audit = choicesValid ? parsed.builder.build(AuditLimits.DEFAULTS) : null;
        Blocker same = audit == null ? null : sameQuestion(service, audit);
        Blocker blocker = same != null ? same : blocker(service, now, parsed.scheduledFor, parsed.schedule);
        Map<String, Object> body = Responses.body();
        body.put("valid", Boolean.valueOf(valid));
        body.put("issues", issues(parsed));
        List<Object> folders = new ArrayList<Object>();
        for (FolderAdvisor.Check check : parsed.folders) {
            folders.add(check.toMap());
        }
        body.put("folders", folders);
        body.put("missing", missing(request));
        body.put("nextSlot", nextSlot(service, now));
        body.put("canStart", Boolean.valueOf(valid && blocker == null));
        body.put("blockedBy", blocker == null ? null : blocker.message);
        body.put("blockCode", blocker == null ? null : blocker.code);
        body.put("nextAllowedAt", blocker == null ? null : Responses.iso(blocker.nextAllowedAt));
        body.put("activeSameQuestion", same == null ? null : same.activeRunId);
        body.put("limit", cap.describe());
        body.put("runsLeft", Integer.valueOf(AuditGate.state(service, cap, staleAfter, now).runsLeft));
        AuditRun waiting = RunStore.findScheduled(service);
        body.put("scheduledAlready", waiting == null || waiting.getScheduledFor() == null ? null
                : window.format(waiting.getScheduledFor()));
        body.put("latestReport", audit == null ? null : latestReport(service, audit));
        Responses.write(response, 200, body);
    }

    private static boolean onlyTheTimeIsWrong(List<ValidationIssue> issues) {
        for (ValidationIssue issue : issues) {
            if (!issue.field.startsWith("scheduled")) {
                return false;
            }
        }
        return true;
    }

    /** The newest successful report of the same projects and folders, or null. */
    private static Map<String, Object> latestReport(ResourceResolver service, AuditRequest audit) {
        for (AuditRun run : RunStore.list(service)) {
            if (run.getState() == RunState.SUCCEEDED && run.getDeleteRequestedBy() == null && asks(run, audit)) {
                Map<String, Object> report = Responses.body();
                report.put("runId", run.getId());
                report.put("finishedAt", Responses.iso(run.getFinishedAt()));
                return report;
            }
        }
        return null;
    }

    private static boolean asks(AuditRun run, AuditRequest audit) {
        try {
            return audit.sameQuestion(run.getRequest(AuditLimits.DEFAULTS));
        } catch (IllegalArgumentException e) {
            // a damaged record answers nothing
            return false;
        }
    }

    void start(SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service)
            throws IOException, PersistenceException {
        String source = request.getParameter("reuse");
        if (source != null && !source.isEmpty()) {
            Responses.message(response, 400, NO_REUSE);
            return;
        }
        Instant now = Instant.now();
        Parsed parsed = parse(request, now);
        if (!parsed.issues.isEmpty()) {
            Map<String, Object> body = Responses.message(parsed.issues.get(0).message);
            body.put("issues", issues(parsed));
            Responses.write(response, 400, body);
            return;
        }
        AuditRequest audit = parsed.builder.build(AuditLimits.DEFAULTS);
        Blocker blocker = sameQuestion(service, audit);
        if (blocker == null) {
            blocker = blocker(service, now, parsed.scheduledFor, parsed.schedule);
        }
        if (blocker != null) {
            refuse(response, blocker, now);
            return;
        }
        AuditRun run;
        if (parsed.schedule) {
            run = RunStore.createScheduled(service, audit, now, parsed.scheduledFor);
            if (run == null) {
                // another request took the place after this one was checked
                refuse(response, alreadyScheduled(RunStore.findScheduled(service)), now);
                return;
            }
        } else {
            run = RunStore.create(service, audit, now);
        }
        boolean accepted = parsed.schedule ? StageQueues.schedule(jobManager, run.getId(), parsed.scheduledFor)
                : StageQueues.of(jobManager).add(AuditStage.PREPARE, run.getId());
        if (!accepted) {
            // nothing will ever pick this run up, so it must not stay waiting
            closer(jobManager).abandon(service, run.getId(), "The audit could not be queued.");
            Responses.message(response, 500, "The audit could not be queued. Reference: " + run.getId());
            return;
        }
        LOG.info("Audit run {} {} by {} (projects {})", run.getId(),
                parsed.schedule ? "scheduled for " + parsed.scheduledFor : "queued", audit.getRequestedBy(), audit.getProjects());
        String text = (parsed.schedule ? "Scheduled for " + window.format(parsed.scheduledFor) + "." : "Queued.")
                + " You will get an Inbox notification when it is finished.";
        Map<String, Object> body = Responses.message(text);
        body.put("runId", run.getId());
        Responses.write(response, 202, body);
    }

    private static void refuse(SlingHttpServletResponse response, Blocker blocker, Instant now) throws IOException {
        Map<String, Object> body = Responses.message(blocker.message);
        body.put("blockCode", blocker.code);
        if (blocker.nextAllowedAt != null) {
            response.setHeader("Retry-After", Long.toString(Math.max(1L, Duration.between(now, blocker.nextAllowedAt).getSeconds())));
            body.put("nextAllowedAt", Responses.iso(blocker.nextAllowedAt));
        }
        if (blocker.activeRunId != null) {
            body.put("activeRunId", blocker.activeRunId);
        }
        Responses.write(response, blocker.status, body);
    }

    /** A pipeline that can only close runs, for the few cases in which a request has to. */
    static StagePipeline closer(JobManager jobManager) {
        return new StagePipeline(StageQueues.of(jobManager), new InboxNotifier(), null, null, new WorkflowFailureAlert(),
                Clock.systemUTC());
    }

    private boolean hasUnfinishedRun(ResourceResolver service, Instant now) {
        for (AuditRun run : RunStore.list(service)) {
            if (run.getState() != RunState.SCHEDULED && !run.getState().isFinished() && run.getStopRequestedBy() == null
                    && run.getUpdatedAt() != null && run.getUpdatedAt().plus(staleAfter).isAfter(now)) {
                return true;
            }
        }
        return false;
    }
}
