package com.dept.addons.core.audit.web;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditPreflight;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditRunCap;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.AuditServiceAccess;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.PageStatusFilter;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.audit.job.StageQueues;
import com.dept.addons.core.audit.notify.InboxNotifier;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StagePipeline;
import com.dept.addons.core.common.repository.ProjectFolders;
import com.dept.addons.core.common.util.Json;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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
 *       {@code template}, {@code pageStatus}. Answers 202 with the run id; 400 with the problems; 409 while another run is
 *       queued or running; 429 with {@code Retry-After} when the run limit is used up; 503 when switched off;</li>
 *   <li>{@code POST .stop.json}: {@code runId}.</li>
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
                write(response, 200, choices(request.getResourceResolver()));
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
        if (!start && !validate && !"stop".equals(selector)) {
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
    }

    private static Parsed parse(SlingHttpServletRequest request) {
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

    /** Why no run may start at this moment, whatever it asks for. */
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

    private static Blocker blocker(ResourceResolver service, AuditGate.State gate, RunCap cap, Duration staleAfter, Instant now) {
        if (!gate.available) {
            return new Blocker(503, "The audit's storage is not ready. Ask an administrator to check the server log.", null);
        }
        if (gate.activeRunId != null || hasUnfinishedRun(service, staleAfter, now)) {
            return new Blocker(409, "An audit is already queued or running.", null);
        }
        if (gate.runsLeft == 0) {
            return new Blocker(429, "The limit of " + cap.describe() + " is reached.", gate.nextAllowedAt);
        }
        return null;
    }

    private void validate(SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service) throws IOException {
        Parsed parsed = parse(request);
        Instant now = Instant.now();
        RunCap cap = runCap.get();
        Duration staleAfter = runtime.staleAfter();
        AuditGate.State gate = AuditGate.state(service, cap, staleAfter, now);
        Blocker blocker = blocker(service, gate, cap, staleAfter, now);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("valid", Boolean.valueOf(parsed.issues.isEmpty()));
        body.put("issues", describe(parsed.issues));
        body.put("canStart", Boolean.valueOf(parsed.issues.isEmpty() && blocker == null));
        body.put("blockedBy", blocker == null ? null : blocker.message);
        body.put("nextAllowedAt", blocker == null ? null : iso(blocker.nextAllowedAt));
        body.put("limit", cap.describe());
        body.put("runsLeft", Integer.valueOf(gate.runsLeft));
        write(response, 200, body);
    }

    private void start(SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service)
            throws IOException, PersistenceException {
        Parsed parsed = parse(request);
        if (!parsed.issues.isEmpty()) {
            Map<String, Object> body = message(parsed.issues.get(0).message);
            body.put("issues", describe(parsed.issues));
            write(response, 400, body);
            return;
        }
        Instant now = Instant.now();
        RunCap cap = runCap.get();
        Duration staleAfter = runtime.staleAfter();
        Blocker blocker = blocker(service, AuditGate.state(service, cap, staleAfter, now), cap, staleAfter, now);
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
        AuditRun run = RunStore.create(service, audit, now);
        if (!StageQueues.of(jobManager).add(AuditStage.PREPARE, run.getId())) {
            // nothing will ever pick this run up, so it must not stay queued
            new StagePipeline(StageQueues.of(jobManager), new InboxNotifier(), null, null, Clock.systemUTC())
                    .abandon(service, run.getId(), "The audit could not be queued.");
            write(response, 500, message("The audit could not be queued. Reference: " + run.getId()));
            return;
        }
        LOG.info("Audit run {} queued by {} ({}, projects {})", run.getId(), audit.getRequestedBy(), audit.getFocus().getId(),
                audit.getProjects());
        Map<String, Object> body = message("Queued. You will get an Inbox notification when it is finished.");
        body.put("runId", run.getId());
        write(response, 202, body);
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
            if (!run.getState().isFinished() && run.getStopRequestedBy() == null && run.getUpdatedAt() != null
                    && run.getUpdatedAt().plus(staleAfter).isAfter(now)) {
                return true;
            }
        }
        return false;
    }

    private void stop(SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service)
            throws IOException, PersistenceException {
        String runId = request.getParameter("runId");
        if (RunStore.find(service, runId) == null) {
            write(response, 404, message("There is no such run."));
            return;
        }
        String user = request.getResourceResolver().getUserID();
        if (!RunStore.requestStop(service, runId, user)) {
            write(response, 409, message("This run is already finished."));
            return;
        }
        LOG.info("Audit run {}: stop asked for by {}", runId, user);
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
