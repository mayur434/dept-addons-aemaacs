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
import com.dept.addons.core.common.util.Json;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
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
 *   <li>{@code GET .runs.json}: whether the audit is on, the run limit, and the stored runs;</li>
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
        "sling.servlet.selectors=runs",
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
        if (!"runs".equals(request.getRequestPathInfo().getSelectorString())) {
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
        if (!start && !"stop".equals(selector)) {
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
            } else {
                stop(request, response, service);
            }
        } catch (LoginException | PersistenceException | RuntimeException e) {
            unexpected(response, e);
        }
    }

    private void start(SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service)
            throws IOException, PersistenceException {
        AuditFocus focus;
        PageStatusFilter pages;
        try {
            focus = AuditFocus.fromId(request.getParameter("focus"));
            String wanted = request.getParameter("pageStatus");
            pages = wanted == null ? PageStatusFilter.ALL : PageStatusFilter.fromId(wanted);
        } catch (IllegalArgumentException e) {
            write(response, 400, message("Choose what you want to know."));
            return;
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
        List<ValidationIssue> issues = builder.validate(AuditLimits.DEFAULTS);
        if (issues.isEmpty()) {
            // as the caller: nobody learns about folders they cannot read
            issues = AuditPreflight.check(caller, builder.build(AuditLimits.DEFAULTS), AuditLimits.DEFAULTS);
        }
        if (!issues.isEmpty()) {
            Map<String, Object> body = message(issues.get(0).message);
            body.put("issues", describe(issues));
            write(response, 400, body);
            return;
        }

        Instant now = Instant.now();
        RunCap cap = runCap.get();
        Duration staleAfter = runtime.staleAfter();
        AuditGate.State gate = AuditGate.state(service, cap, staleAfter, now);
        if (!gate.available) {
            write(response, 503, message("The audit's storage is not ready. Ask an administrator to check the server log."));
            return;
        }
        if (gate.activeRunId != null || hasUnfinishedRun(service, staleAfter, now)) {
            write(response, 409, message("An audit is already queued or running."));
            return;
        }
        if (gate.runsLeft == 0) {
            long seconds = Math.max(1L, Duration.between(now, gate.nextAllowedAt).getSeconds());
            response.setHeader("Retry-After", Long.toString(seconds));
            Map<String, Object> body = message("The limit of " + cap.describe() + " is reached.");
            body.put("nextAllowedAt", iso(gate.nextAllowedAt));
            write(response, 429, body);
            return;
        }
        AuditRun run = RunStore.create(service, builder.build(AuditLimits.DEFAULTS), now);
        if (!StageQueues.of(jobManager).add(AuditStage.PREPARE, run.getId())) {
            // nothing will ever pick this run up, so it must not stay queued
            new StagePipeline(StageQueues.of(jobManager), new InboxNotifier(), null, Clock.systemUTC())
                    .abandon(service, run.getId(), "The audit could not be queued.");
            write(response, 500, message("The audit could not be queued. Reference: " + run.getId()));
            return;
        }
        LOG.info("Audit run {} queued by {} ({}, projects {})", run.getId(), caller.getUserID(), focus.getId(),
                run.getRequest(AuditLimits.DEFAULTS).getProjects());
        Map<String, Object> body = message("Queued. You will get an Inbox notification when it is finished.");
        body.put("runId", run.getId());
        write(response, 202, body);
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
