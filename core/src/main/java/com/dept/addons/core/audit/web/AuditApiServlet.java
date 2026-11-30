package com.dept.addons.core.audit.web;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditPause;
import com.dept.addons.core.audit.AuditPreflight;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditRunCap;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.AuditScheduleRules;
import com.dept.addons.core.audit.AuditServiceAccess;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.PageStatusFilter;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.audit.ScheduleWindow;
import com.dept.addons.core.audit.job.AuditHousekeepingJob;
import com.dept.addons.core.audit.job.StageQueues;
import com.dept.addons.core.audit.notify.InboxNotifier;
import com.dept.addons.core.audit.notify.WorkflowFailureAlert;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StagePipeline;
import com.dept.addons.core.common.repository.ProjectFolders;
import com.dept.addons.core.common.util.Json;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.jcr.RepositoryException;
import javax.jcr.Session;
import javax.servlet.Servlet;
import org.apache.sling.api.SlingHttpServletRequest;
import org.apache.sling.api.SlingHttpServletResponse;
import org.apache.sling.api.resource.LoginException;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;
import org.apache.sling.api.servlets.SlingAllMethodsServlet;
import org.apache.sling.event.jobs.JobManager;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Bound to {@code /apps/dept-addons/consoles/audit-api}:
 *
 * <ul>
 *   <li>{@code GET .projects.json}: what the console offers: the focuses and the projects the caller can read;</li>
 *   <li>{@code GET .runs.json}: whether the audit is on, the run limit, and the stored runs;</li>
 *   <li>{@code POST .validate.json}: the same parameters as a start; answers what is wrong with them and whether a run may
 *       start now. Nothing is stored;</li>
 *   <li>{@code POST .start.json}: {@code focus}, {@code project} (repeated), {@code contentRoot},
 *       {@code experienceFragmentRoot}, {@code includeExperienceFragments}, {@code component}, {@code componentGroup},
 *       {@code template}, {@code pageStatus}; {@code when=schedule} with {@code scheduledDate} (yyyy-MM-dd) and
 *       {@code scheduledTime} (HH:mm) in the environment's time zone schedules the run once instead of starting it now.
 *       Answers 202 with the run id; 400 with the problems; 409 while paused, while another run is queued or running, or
 *       while one is already scheduled; 429 with {@code Retry-After} when the run limit is used up; 503 when switched
 *       off;</li>
 *   <li>{@code POST .stop.json}: {@code runId}; stops a run, or cancels a scheduled one;</li>
 *   <li>{@code POST .delete.json}: {@code runId} of a finished run; the clean-up job removes it in the background;</li>
 *   <li>{@code POST .resume.json}: lets audits run again after a pause.</li>
 * </ul>
 *
 * Only people who may write {@value #CONTROL} (the audit administrators) may use it. No request parameter can switch a
 * check off. The run limit answered here is a courtesy; the prepare stage decides.
 */
@Component(service = Servlet.class, configurationPolicy = ConfigurationPolicy.REQUIRE, property = {
        "sling.servlet.resourceTypes=dept-addons/audit/api",
        "sling.servlet.methods=GET",
        "sling.servlet.methods=POST",
        "sling.servlet.selectors=projects",
        "sling.servlet.selectors=runs",
        "sling.servlet.selectors=validate",
        "sling.servlet.selectors=start",
        "sling.servlet.selectors=stop",
        "sling.servlet.selectors=delete",
        "sling.servlet.selectors=resume",
        "sling.servlet.extensions=json"
})
public class AuditApiServlet extends SlingAllMethodsServlet {

    static final String CONTROL = "/var/dept-addons/audit/control";
    static final String OFF = "Component Audit is not available on this environment.";

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = LoggerFactory.getLogger(AuditApiServlet.class);

    @Reference
    private transient ResourceResolverFactory resolverFactory;

    @Reference
    private transient JobManager jobManager;

    @Reference
    private transient AuditStatus status;

    @Reference
    private transient AuditRunCap runCap;

    @Reference
    private transient AuditRuntime runtime;

    @Reference
    private transient AuditScheduleRules scheduleRules;

    @Override
    protected void doGet(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        String view = request.getRequestPathInfo().getSelectorString();
        boolean projects = "projects".equals(view);
        if (!projects && !"runs".equals(view)) {
            write(response, 404, message("Unknown request"));
            return;
        }
        if (!mayControl(request.getResourceResolver())) {
            write(response, 403, message("You do not have permission to use Component Audit."));
            return;
        }
        if (!status.isEnabled()) {
            Map<String, Object> body = message(OFF);
            body.put("enabled", Boolean.FALSE);
            write(response, 200, body);
            return;
        }
        if (projects) {
            try {
                Map<String, Object> body = choices(request.getResourceResolver());
                body.put("schedule", describe(scheduleRules.get(), Instant.now()));
                write(response, 200, body);
            } catch (RuntimeException e) {
                unexpected(response, e);
            }
            return;
        }
        try (ResourceResolver service = AuditServiceAccess.open(resolverFactory)) {
            RunCap cap = runCap.get();
            AuditGate.State gate = AuditGate.state(service, cap, runtime.staleAfter(), Instant.now());
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("enabled", Boolean.TRUE);
            body.put("limit", cap.describe());
            body.put("runsLeft", Integer.valueOf(gate.runsLeft));
            body.put("nextAllowedAt", iso(gate.nextAllowedAt));
            body.put("activeRunId", gate.activeRunId);
            body.put("pause", describe(AuditPause.read(service)));
            body.put("schedule", describe(scheduleRules.get(), Instant.now()));
            List<Object> runs = new ArrayList<Object>();
            for (AuditRun run : RunStore.list(service)) {
                runs.add(describe(run));
            }
            body.put("runs", runs);
            write(response, 200, body);
        } catch (LoginException | RuntimeException e) {
            unexpected(response, e);
        }
    }

    @Override
    protected void doPost(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        String selector = request.getRequestPathInfo().getSelectorString();
        boolean start = "start".equals(selector);
        boolean validate = "validate".equals(selector);
        boolean delete = "delete".equals(selector);
        boolean resume = "resume".equals(selector);
        if (!start && !validate && !delete && !resume && !"stop".equals(selector)) {
            write(response, 404, message("Unknown request"));
            return;
        }
        ResourceResolver caller = request.getResourceResolver();
        if (!mayControl(caller)) {
            write(response, 403, message("You do not have permission to use Component Audit."));
            return;
        }
        if (!status.isEnabled()) {
            write(response, 503, message(OFF));
            return;
        }
        try (ResourceResolver service = AuditServiceAccess.open(resolverFactory)) {
            if (start) {
                start(request, response, service);
            } else if (validate) {
                validate(request, response, service);
            } else if (delete) {
                delete(request, response, service);
            } else if (resume) {
                resume(request, response, service);
            } else {
                stop(request, response, service);
            }
        } catch (LoginException | PersistenceException | RuntimeException e) {
            unexpected(response, e);
        }
    }

    /** The caller's request and everything wrong with it; the builder is null when the focus itself is unknown. */
    private static final class Parsed {
        AuditRequest.Builder builder;
        List<ValidationIssue> issues;
        boolean schedule;
        /** When a scheduled run is due; null for "run now" or when the date and time are not usable. */
        Instant scheduledFor;
    }

    private Parsed parse(SlingHttpServletRequest request, Instant now) {
        Parsed parsed = parseChoices(request);
        parsed.schedule = "schedule".equals(request.getParameter("when"));
        if (parsed.schedule) {
            ScheduleWindow window = scheduleRules.get();
            String problem;
            try {
                parsed.scheduledFor = window.at(LocalDate.parse(String.valueOf(request.getParameter("scheduledDate"))),
                        LocalTime.parse(String.valueOf(request.getParameter("scheduledTime"))));
                problem = window.problem(parsed.scheduledFor, now);
            } catch (DateTimeParseException e) {
                problem = "Choose the date and time to start.";
            }
            if (problem != null) {
                parsed.scheduledFor = null;
                List<ValidationIssue> issues = new ArrayList<ValidationIssue>(parsed.issues);
                issues.add(new ValidationIssue("scheduledFor", "invalid", problem));
                parsed.issues = issues;
            }
        }
        return parsed;
    }

    private static Parsed parseChoices(SlingHttpServletRequest request) {
        Parsed parsed = new Parsed();
        AuditFocus focus;
        PageStatusFilter pages;
        try {
            focus = AuditFocus.fromId(request.getParameter("focus"));
            String wanted = request.getParameter("pageStatus");
            pages = wanted == null ? PageStatusFilter.ALL : PageStatusFilter.fromId(wanted);
        } catch (IllegalArgumentException e) {
            parsed.issues = Collections.singletonList(new ValidationIssue("focus", "required", "Choose what you want to know."));
            return parsed;
        }
        ResourceResolver caller = request.getResourceResolver();
        AuditRequest.Builder builder = AuditRequest.builder(focus, caller.getUserID()).pageStatus(pages)
                .includeExperienceFragments("true".equals(request.getParameter("includeExperienceFragments")));
        for (String value : values(request, "project")) {
            builder.project(value);
        }
        for (String value : values(request, "contentRoot")) {
            builder.contentRoot(value);
        }
        for (String value : values(request, "experienceFragmentRoot")) {
            builder.experienceFragmentRoot(value);
        }
        for (String value : values(request, "component")) {
            builder.component(value);
        }
        for (String value : values(request, "componentGroup")) {
            builder.componentGroup(value);
        }
        for (String value : values(request, "template")) {
            builder.template(value);
        }
        parsed.builder = builder;
        parsed.issues = builder.validate(AuditLimits.DEFAULTS);
        if (parsed.issues.isEmpty()) {
            // as the caller: nobody learns about folders they cannot read
            parsed.issues = AuditPreflight.check(caller, builder.build(AuditLimits.DEFAULTS), AuditLimits.DEFAULTS);
        }
        return parsed;
    }

    /** Why a run may not start or be scheduled. */
    private static final class Blocker {
        final int status;
        final String message;
        final Instant nextAllowedAt;

        Blocker(int status, String message, Instant nextAllowedAt) {
            this.status = status;
            this.message = message;
            this.nextAllowedAt = nextAllowedAt;
        }
    }

    /**
     * Why no run may start now, or be scheduled for the given moment, whatever it asks for. A scheduled run does not wait for
     * the runs of today, but there is only ever one of them, and the limit must leave room for it at its time.
     */
    private Blocker blocker(ResourceResolver service, Instant now, Instant scheduledFor, boolean schedule) {
        RunCap cap = runCap.get();
        Duration staleAfter = runtime.staleAfter();
        AuditGate.State gate = AuditGate.state(service, cap, staleAfter, now);
        if (!gate.available) {
            return new Blocker(503, "The audit's storage is not ready. Ask an administrator to check the server log.", null);
        }
        if (AuditPause.read(service).paused) {
            return new Blocker(409, "Audits are paused after repeated failures. An audit administrator must resume them (Reports tab).", null);
        }
        if (!schedule) {
            if (gate.activeRunId != null || hasUnfinishedRun(service, staleAfter, now)) {
                return new Blocker(409, "An audit is already queued or running.", null);
            }
            return gate.runsLeft == 0 ? new Blocker(429, "The limit of " + cap.describe() + " is reached.", gate.nextAllowedAt) : null;
        }
        AuditRun waiting = RunStore.findScheduled(service);
        if (waiting != null && waiting.getScheduledFor() != null) {
            return new Blocker(409, "An audit is already scheduled for " + scheduleRules.get().format(waiting.getScheduledFor())
                    + ". Cancel it first.", null);
        }
        if (scheduledFor != null) {
            AuditGate.State then = AuditGate.state(service, cap, staleAfter, scheduledFor);
            if (then.runsLeft == 0) {
                return new Blocker(429, "The limit of " + cap.describe() + " is already used up at that time.", then.nextAllowedAt);
            }
        }
        return null;
    }

    private void validate(SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service) throws IOException {
        Instant now = Instant.now();
        Parsed parsed = parse(request, now);
        Blocker blocker = blocker(service, now, parsed.scheduledFor, parsed.schedule);
        RunCap cap = runCap.get();
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("valid", Boolean.valueOf(parsed.issues.isEmpty()));
        body.put("issues", describe(parsed.issues));
        body.put("canStart", Boolean.valueOf(parsed.issues.isEmpty() && blocker == null));
        body.put("blockedBy", blocker == null ? null : blocker.message);
        body.put("nextAllowedAt", blocker == null ? null : iso(blocker.nextAllowedAt));
        body.put("limit", cap.describe());
        body.put("runsLeft", Integer.valueOf(AuditGate.state(service, cap, runtime.staleAfter(), now).runsLeft));
        AuditRun waiting = RunStore.findScheduled(service);
        body.put("scheduledAlready", waiting == null || waiting.getScheduledFor() == null ? null
                : scheduleRules.get().format(waiting.getScheduledFor()));
        write(response, 200, body);
    }

    private void start(SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service)
            throws IOException, PersistenceException {
        Instant now = Instant.now();
        Parsed parsed = parse(request, now);
        if (!parsed.issues.isEmpty()) {
            Map<String, Object> body = message(parsed.issues.get(0).message);
            body.put("issues", describe(parsed.issues));
            write(response, 400, body);
            return;
        }
        Blocker blocker = blocker(service, now, parsed.scheduledFor, parsed.schedule);
        if (blocker != null) {
            Map<String, Object> body = message(blocker.message);
            if (blocker.nextAllowedAt != null) {
                response.setHeader("Retry-After", Long.toString(Math.max(1L, Duration.between(now, blocker.nextAllowedAt).getSeconds())));
                body.put("nextAllowedAt", iso(blocker.nextAllowedAt));
            }
            write(response, blocker.status, body);
            return;
        }
        AuditRequest audit = parsed.builder.build(AuditLimits.DEFAULTS);
        AuditRun run = RunStore.create(service, audit, now, parsed.scheduledFor);
        boolean accepted = parsed.schedule ? StageQueues.schedule(jobManager, run.getId(), parsed.scheduledFor)
                : StageQueues.of(jobManager).add(AuditStage.PREPARE, run.getId());
        if (!accepted) {
            // nothing will ever pick this run up, so it must not stay waiting
            closer().abandon(service, run.getId(), "The audit could not be queued.");
            write(response, 500, message("The audit could not be queued. Reference: " + run.getId()));
            return;
        }
        LOG.info("Audit run {} {} by {} ({}, projects {})", run.getId(),
                parsed.schedule ? "scheduled for " + parsed.scheduledFor : "queued", audit.getRequestedBy(), audit.getFocus().getId(),
                audit.getProjects());
        Map<String, Object> body = message(parsed.schedule
                ? "Scheduled for " + scheduleRules.get().format(parsed.scheduledFor)
                        + ". You will get an Inbox notification when it is finished."
                : "Queued. You will get an Inbox notification when it is finished.");
        body.put("runId", run.getId());
        write(response, 202, body);
    }

    /** A pipeline that can only close runs, for the few cases in which a request has to. */
    private StagePipeline closer() {
        return new StagePipeline(StageQueues.of(jobManager), new InboxNotifier(), null, null, new WorkflowFailureAlert(),
                Clock.systemUTC());
    }

    private void delete(SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service)
            throws IOException, PersistenceException {
        String runId = request.getParameter("runId");
        if (RunStore.find(service, runId) == null) {
            write(response, 404, message("There is no such run."));
            return;
        }
        String user = request.getResourceResolver().getUserID();
        if (!RunStore.requestDelete(service, runId, user)) {
            write(response, 409, message("Stop or cancel this run before deleting it."));
            return;
        }
        LOG.info("Audit run {}: deletion asked for by {}", runId, user);
        // the clean-up job does the removing, in the background; the daily run would catch it too
        if (jobManager.addJob(AuditHousekeepingJob.TOPIC, Collections.<String, Object>singletonMap("requestedBy", user)) == null) {
            LOG.warn("The clean-up could not be queued; run {} is removed by the daily clean-up", runId);
        }
        write(response, 202, message("The run and its notifications are being removed."));
    }

    private void resume(SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service)
            throws IOException, PersistenceException {
        if (!AuditPause.resume(service)) {
            write(response, 409, message("Audits are not paused."));
            return;
        }
        LOG.info("Component Audit resumed by {}", request.getResourceResolver().getUserID());
        write(response, 202, message("Audits can run again."));
    }

    private static Map<String, Object> describe(AuditPause.State pause) {
        if (!pause.paused) {
            return null;
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("since", iso(pause.since));
        List<Object> failures = new ArrayList<Object>();
        for (AuditPause.Failure failure : pause.failures) {
            Map<String, Object> one = new LinkedHashMap<String, Object>();
            one.put("runId", failure.runId);
            one.put("at", iso(failure.at));
            one.put("message", failure.message);
            failures.add(one);
        }
        out.put("failures", failures);
        return out;
    }

    private static Map<String, Object> describe(ScheduleWindow window, Instant now) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("zone", window.getZone().getId());
        out.put("zoneName", window.zoneName());
        out.put("allowed", window.describe());
        out.put("today", now.atZone(window.getZone()).toLocalDate().toString());
        out.put("lastDay", now.atZone(window.getZone()).toLocalDate().plusDays(ScheduleWindow.DAYS_AHEAD).toString());
        return out;
    }

    /** What the console offers. Projects and folders are read as the caller. */
    private static Map<String, Object> choices(ResourceResolver caller) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("enabled", Boolean.TRUE);
        body.put("maxProjects", Integer.valueOf(AuditLimits.MAX_PROJECTS));
        List<Object> focuses = new ArrayList<Object>();
        for (AuditFocus focus : AuditFocus.values()) {
            Map<String, Object> one = new LinkedHashMap<String, Object>();
            one.put("id", focus.getId());
            one.put("label", focus.getLabel());
            one.put("description", focus.getDescription());
            one.put("readsContent", Boolean.valueOf(focus.readsContent()));
            focuses.add(one);
        }
        body.put("focuses", focuses);
        List<Object> projects = new ArrayList<Object>();
        for (String name : ProjectFolders.names(caller)) {
            Map<String, Object> one = new LinkedHashMap<String, Object>();
            one.put("name", name);
            one.put("contentFolder", existing(caller, "/content/" + name));
            one.put("experienceFragmentFolder", existing(caller, "/content/experience-fragments/" + name));
            projects.add(one);
        }
        body.put("projects", projects);
        return body;
    }

    private static String existing(ResourceResolver caller, String path) {
        return caller.getResource(path) == null ? null : path;
    }

    private static boolean hasUnfinishedRun(ResourceResolver service, Duration staleAfter, Instant now) {
        for (AuditRun run : RunStore.list(service)) {
            if (run.getState() != RunState.SCHEDULED && !run.getState().isFinished() && run.getStopRequestedBy() == null
                    && run.getUpdatedAt() != null && run.getUpdatedAt().plus(staleAfter).isAfter(now)) {
                return true;
            }
        }
        return false;
    }

    private void stop(SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service)
            throws IOException, PersistenceException {
        String runId = request.getParameter("runId");
        AuditRun run = RunStore.find(service, runId);
        if (run == null) {
            write(response, 404, message("There is no such run."));
            return;
        }
        boolean scheduled = run.getState() == RunState.SCHEDULED;
        String user = request.getResourceResolver().getUserID();
        if (!RunStore.requestStop(service, runId, user)) {
            write(response, 409, message("This run is already finished."));
            return;
        }
        LOG.info("Audit run {}: stop asked for by {}", runId, user);
        if (scheduled) {
            StageQueues.unschedule(jobManager, runId);
            // queued now, so the run is closed and its requester told in the background
            if (!StageQueues.of(jobManager).add(AuditStage.PREPARE, runId)) {
                closer().abandon(service, runId, "The cancelled audit could not be closed in the background.");
            }
            write(response, 202, message("The scheduled audit is cancelled."));
            return;
        }
        write(response, 202, message("The run stops at its next step."));
    }

    static boolean mayControl(ResourceResolver caller) {
        Session session = caller.adaptTo(Session.class);
        if (session == null) {
            return false;
        }
        try {
            return session.hasPermission(CONTROL, Session.ACTION_SET_PROPERTY);
        } catch (RepositoryException e) {
            LOG.warn("The permission check failed", e);
            return false;
        }
    }

    private static String[] values(SlingHttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        return values == null ? new String[0] : values;
    }

    private static Map<String, Object> describe(AuditRun run) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", run.getId());
        out.put("state", run.getState().name());
        out.put("stage", run.getStage() == null ? null : run.getStage().getId());
        out.put("requestedBy", run.getRequestedBy());
        out.put("scheduledFor", iso(run.getScheduledFor()));
        out.put("deleteRequestedBy", run.getDeleteRequestedBy());
        try {
            AuditRequest request = run.getRequest(AuditLimits.DEFAULTS);
            out.put("focus", request.getFocus().getLabel());
            out.put("projects", request.getProjects());
            out.put("contentRoots", request.getContentRoots());
            out.put("experienceFragmentRoots", request.getExperienceFragmentRoots());
            out.put("pageStatus", request.getPageStatus().getId());
            List<String> plan = new ArrayList<String>();
            for (AuditStage stage : request.plan()) {
                plan.add(stage.getId());
            }
            out.put("plan", plan);
        } catch (IllegalArgumentException e) {
            LOG.warn("The record of audit run {} holds a request that is no longer valid", run.getId(), e);
        }
        out.put("createdAt", iso(run.getCreatedAt()));
        out.put("startedAt", iso(run.getStartedAt()));
        out.put("finishedAt", iso(run.getFinishedAt()));
        out.put("nextAllowedAt", iso(run.getNextAllowedAt()));
        out.put("message", run.getMessage());
        out.put("stopRequestedBy", run.getStopRequestedBy());
        out.put("steps", run.getStageLog());
        out.put("counts", run.getCounts());
        out.put("notifications", run.getNotificationIds() == null ? 0 : run.getNotificationIds().size());
        out.put("notificationProblem", run.getNotificationProblem());
        return out;
    }

    private static List<Object> describe(List<ValidationIssue> issues) {
        List<Object> out = new ArrayList<Object>();
        for (ValidationIssue issue : issues) {
            Map<String, Object> one = new LinkedHashMap<String, Object>();
            one.put("field", issue.field);
            one.put("code", issue.code);
            one.put("message", issue.message);
            out.add(one);
        }
        return out;
    }

    private static String iso(Instant instant) {
        return instant == null ? null : instant.toString();
    }

    private static void unexpected(SlingHttpServletResponse response, Exception e) throws IOException {
        String reference = UUID.randomUUID().toString().substring(0, 8);
        LOG.error("An audit request failed (reference {})", reference, e);
        write(response, 500, message("Something went wrong on the server; nothing was changed. Reference: " + reference));
    }

    private static Map<String, Object> message(String text) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("message", text);
        return body;
    }

    private static void write(SlingHttpServletResponse response, int status, Map<String, Object> body) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(Json.write(body));
    }
}
