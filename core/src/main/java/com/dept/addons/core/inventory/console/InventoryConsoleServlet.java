package com.dept.addons.core.inventory.console;

import com.dept.addons.core.inventory.cron.ScheduleCheck;
import com.dept.addons.core.inventory.refresh.RefreshJob;
import com.dept.addons.core.inventory.refresh.RunHistory;
import com.dept.addons.core.inventory.refresh.RunRecord;
import com.dept.addons.core.inventory.refresh.ScheduleService;
import com.dept.addons.core.inventory.settings.InventorySettings;
import com.dept.addons.core.inventory.settings.ProjectSettings;
import com.dept.addons.core.inventory.settings.SettingsJson;
import com.dept.addons.core.inventory.settings.SettingsValidator;
import com.dept.addons.core.inventory.settings.ValidationIssue;
import com.dept.addons.core.inventory.snapshot.Json;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.jcr.RepositoryException;
import javax.jcr.Session;
import javax.jcr.security.AccessControlManager;
import javax.jcr.security.Privilege;
import javax.servlet.Servlet;
import org.apache.sling.api.SlingHttpServletRequest;
import org.apache.sling.api.SlingHttpServletResponse;
import org.apache.sling.api.resource.LoginException;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;
import org.apache.sling.api.servlets.SlingAllMethodsServlet;
import org.apache.sling.event.jobs.Job;
import org.apache.sling.event.jobs.JobManager;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Component Library Setup console's API, bound to a resource type (not a path), Author only (it needs the
 * configuration that exists only under {@code config.author}).
 *
 * <ul>
 *   <li>{@code GET .settings.json}: the saved settings, their validation result and what the form needs to know;</li>
 *   <li>{@code GET .projects.json}: the projects found under /apps, with the default roots and whether each root exists;</li>
 *   <li>{@code GET .schedule.json?cron=..}: whether an expression is acceptable and its next three runs;</li>
 *   <li>{@code POST .save.json} with {@code payload} (JSON) and the usual CSRF token: validates, saves, reschedules the
 *       refresh and, when the publish switch changed, queues the (un)publish;</li>
 *   <li>{@code POST .run.json}: queues a refresh now (one at a time); {@code POST .stop.json?jobId=..} stops one;</li>
 *   <li>{@code GET .status.json}: the running job, the last runs and whether a schedule is active.</li>
 * </ul>
 *
 * Settings are written as the caller, so repository permissions decide who may save. Discovery and the "root exists"
 * checks run as the read-only service user.
 */
@Component(service = Servlet.class, configurationPolicy = ConfigurationPolicy.REQUIRE, property = {
        // Plain OSGi properties, not @SlingServletResourceTypes: that annotation is not in the AEM 6.5 or 6.6 API jars.
        "sling.servlet.resourceTypes=dept-addons/consoles/api",
        "sling.servlet.methods=GET",
        "sling.servlet.methods=POST",
        "sling.servlet.selectors=settings",
        "sling.servlet.selectors=projects",
        "sling.servlet.selectors=schedule",
        "sling.servlet.selectors=save",
        "sling.servlet.selectors=run",
        "sling.servlet.selectors=stop",
        "sling.servlet.selectors=status",
        "sling.servlet.extensions=json"
})
public class InventoryConsoleServlet extends SlingAllMethodsServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = LoggerFactory.getLogger(InventoryConsoleServlet.class);
    static final String SUBSERVICE = "inventory";

    @Reference
    private transient ResourceResolverFactory resolverFactory;

    @Reference
    private transient JobManager jobManager;

    @Override
    protected void doGet(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        String selector = request.getRequestPathInfo().getSelectorString();
        try {
            if ("settings".equals(selector)) {
                settings(request, response);
            } else if ("projects".equals(selector)) {
                projects(request, response);
            } else if ("schedule".equals(selector)) {
                schedule(request, response);
            } else if ("status".equals(selector)) {
                status(response);
            } else {
                write(response, 404, error("Unknown request"));
            }
        } catch (LoginException e) {
            LOG.error("The service user 'inventory' could not log in", e);
            write(response, 500, error("The add-on's service user is not set up. Check the repository initialisation of DEPT Addons."));
        }
    }

    @Override
    protected void doPost(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        String selector = request.getRequestPathInfo().getSelectorString();
        if ("run".equals(selector)) {
            run(request, response);
            return;
        }
        if ("stop".equals(selector)) {
            stop(request, response);
            return;
        }
        if (!"save".equals(selector)) {
            write(response, 404, error("Unknown request"));
            return;
        }
        ResourceResolver caller = request.getResourceResolver();
        if (!canWrite(caller)) {
            write(response, 403, error("You do not have permission to change the component library settings."));
            return;
        }
        String payload = request.getParameter("payload");
        if (payload == null || payload.isEmpty()) {
            write(response, 400, error("The settings are missing"));
            return;
        }
        InventorySettings parsed;
        try {
            parsed = SettingsJson.parse(payload);
        } catch (SettingsJson.BadRequest e) {
            write(response, 400, error(e.getMessage()));
            return;
        }
        List<ValidationIssue> issues = SettingsValidator.validate(parsed, ZoneId.systemDefault(), Instant.now());
        if (!issues.isEmpty()) {
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("saved", Boolean.FALSE);
            body.put("issues", issuesJson(issues));
            write(response, 422, body);
            return;
        }
        InventorySettings before = SettingsStore.load(caller);
        boolean publishChanged = before.publishEnabled != parsed.publishEnabled;
        if (publishChanged && !canReplicate(caller, parsed.pageParentPath)) {
            write(response, 403, error("You do not have permission to publish or unpublish the library."));
            return;
        }
        try {
            long version = SettingsStore.save(caller, parsed, parsed.version);
            LOG.info("Component library settings saved by {} (version {}, {} project(s), schedule {}, publish {})",
                    caller.getUserID(), version, parsed.projects.size(), parsed.schedule.enabled ? "on" : "off",
                    parsed.publishEnabled ? "on" : "off");
            List<String> scheduleErrors = ScheduleService.apply(jobManager, parsed);
            if (publishChanged) {
                queue(caller, RefreshJob.APPLY_PUBLISH);
            }
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("saved", Boolean.TRUE);
            body.put("version", Long.valueOf(version));
            body.put("scheduled", Boolean.valueOf(parsed.schedule.enabled && scheduleErrors.isEmpty()));
            body.put("scheduleErrors", new ArrayList<Object>(scheduleErrors));
            body.put("publishQueued", Boolean.valueOf(publishChanged));
            write(response, 200, body);
        } catch (SettingsStore.Conflict e) {
            write(response, 409, error(e.getMessage()));
        } catch (PersistenceException e) {
            LOG.error("The settings could not be saved", e);
            write(response, 500, error("The settings could not be saved. See the server log."));
        }
    }

    private void settings(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        ResourceResolver caller = request.getResourceResolver();
        InventorySettings s = SettingsStore.load(caller);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("settings", SettingsJson.toDto(s));
        // A fresh install has nothing selected and says so; the form shows these without blocking the first save.
        body.put("issues", issuesJson(SettingsValidator.validate(s, ZoneId.systemDefault(), Instant.now())));
        Map<String, Object> server = new LinkedHashMap<String, Object>();
        server.put("zone", ZoneId.systemDefault().getId());
        server.put("minRefreshMinutes", Long.valueOf(SettingsValidator.MIN_REFRESH_INTERVAL.toMinutes()));
        body.put("server", server);
        body.put("canWrite", Boolean.valueOf(canWrite(caller)));
        write(response, 200, body);
    }

    private void projects(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException, LoginException {
        InventorySettings saved = SettingsStore.load(request.getResourceResolver());
        Set<String> selected = new HashSet<String>();
        for (ProjectSettings p : saved.projects) {
            selected.add(p.name);
        }
        Map<String, Object> auth = Collections.<String, Object>singletonMap(ResourceResolverFactory.SUBSERVICE, SUBSERVICE);
        List<Object> out = new ArrayList<Object>();
        try (ResourceResolver service = resolverFactory.getServiceResourceResolver(auth)) {
            for (ProjectSettings p : ProjectDiscovery.candidates(service)) {
                Map<String, Object> m = new LinkedHashMap<String, Object>();
                m.put("name", p.name);
                m.put("componentRoot", p.componentRoot());
                m.put("selected", Boolean.valueOf(selected.contains(p.name)));
                m.put("defaults", defaults(p));
                m.put("exists", exists(service, p));
                out.add(m);
            }
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("projects", out);
        write(response, 200, body);
    }

    private static Map<String, Object> defaults(ProjectSettings p) {
        Map<String, Object> d = new LinkedHashMap<String, Object>();
        d.put("contentRoots", new ArrayList<Object>(p.contentRoots));
        d.put("damRoots", new ArrayList<Object>(p.damRoots));
        d.put("confRoots", new ArrayList<Object>(p.confRoots));
        return d;
    }

    /** For every default root: does it exist and can the service user read it. */
    private static Map<String, Object> exists(ResourceResolver service, ProjectSettings p) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("contentRoots", existence(service, p.contentRoots));
        m.put("damRoots", existence(service, p.damRoots));
        m.put("confRoots", existence(service, p.confRoots));
        return m;
    }

    private static List<Object> existence(ResourceResolver service, List<String> paths) {
        List<Object> out = new ArrayList<Object>();
        for (String path : paths) {
            Map<String, Object> e = new LinkedHashMap<String, Object>();
            e.put("path", path);
            e.put("exists", Boolean.valueOf(service.getResource(path) != null));
            out.add(e);
        }
        return out;
    }

    private void run(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        ResourceResolver caller = request.getResourceResolver();
        if (!canWrite(caller)) {
            write(response, 403, error("You do not have permission to run the refresh."));
            return;
        }
        InventorySettings saved = SettingsStore.load(caller);
        List<ValidationIssue> issues = SettingsValidator.validate(saved, ZoneId.systemDefault(), Instant.now());
        if (!issues.isEmpty()) {
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("started", Boolean.FALSE);
            body.put("error", "Save valid settings first.");
            body.put("issues", issuesJson(issues));
            write(response, 422, body);
            return;
        }
        if (saved.publishEnabled && !canReplicate(caller, saved.pageParentPath)) {
            write(response, 403, error("Publishing is on, and you do not have permission to publish."));
            return;
        }
        if (isBusy()) {
            write(response, 409, error("A refresh is already running or waiting."));
            return;
        }
        Job job = queue(caller, null);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("started", Boolean.TRUE);
        body.put("jobId", job.getId());
        write(response, 200, body);
    }

    private void stop(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        if (!canWrite(request.getResourceResolver())) {
            write(response, 403, error("You do not have permission to stop the refresh."));
            return;
        }
        String id = request.getParameter("jobId");
        Job job = id == null ? null : jobManager.getJobById(id);
        if (job == null || !RefreshJob.TOPIC.equals(job.getTopic())) {
            write(response, 404, error("That refresh is not running."));
            return;
        }
        jobManager.stopJobById(id);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("stopRequested", Boolean.TRUE);
        write(response, 200, body);
    }

    private void status(SlingHttpServletResponse response) throws IOException, LoginException {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        Job active = first(JobManager.QueryType.ACTIVE);
        if (active == null) {
            active = first(JobManager.QueryType.QUEUED);
        }
        if (active != null) {
            Map<String, Object> a = new LinkedHashMap<String, Object>();
            a.put("jobId", active.getId());
            a.put("state", String.valueOf(active.getJobState()));
            a.put("trigger", String.valueOf(active.getProperty("trigger")));
            body.put("active", a);
        }
        body.put("scheduled", Boolean.valueOf(ScheduleService.isScheduled(jobManager)));
        Map<String, Object> auth = Collections.<String, Object>singletonMap(ResourceResolverFactory.SUBSERVICE, SUBSERVICE);
        try (ResourceResolver service = resolverFactory.getServiceResourceResolver(auth)) {
            List<RunRecord> runs = RunHistory.latest(service, 5);
            body.put("runs", runs);
        }
        write(response, 200, body);
    }

    private Job first(JobManager.QueryType type) {
        java.util.Collection<Job> jobs = jobManager.findJobs(type, RefreshJob.TOPIC, 1);
        return jobs.isEmpty() ? null : jobs.iterator().next();
    }

    private boolean isBusy() {
        return first(JobManager.QueryType.ACTIVE) != null || first(JobManager.QueryType.QUEUED) != null;
    }

    private Job queue(ResourceResolver caller, String action) {
        Map<String, Object> props = new java.util.HashMap<String, Object>();
        props.put("trigger", "manual");
        props.put("requestedBy", caller.getUserID());
        if (action != null) {
            props.put(RefreshJob.ACTION, action);
        }
        return jobManager.addJob(RefreshJob.TOPIC, props);
    }

    private void schedule(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        String cron = request.getParameter("cron");
        ZoneId zone = ZoneId.systemDefault();
        ScheduleCheck check = ScheduleCheck.check(cron, zone, Instant.now(), SettingsValidator.MIN_REFRESH_INTERVAL, 3);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("valid", Boolean.valueOf(check.isValid()));
        body.put("errors", new ArrayList<Object>(check.errors()));
        List<Object> next = new ArrayList<Object>();
        for (ZonedDateTime t : check.nextRuns()) {
            Map<String, Object> n = new LinkedHashMap<String, Object>();
            n.put("local", t.toLocalDateTime().toString());
            n.put("iso", t.toInstant().toString());
            next.add(n);
        }
        body.put("next", next);
        body.put("zone", zone.getId());
        write(response, 200, body);
    }

    /** True when the caller may create and change nodes in the settings area; the repository enforces it again on save. */
    static boolean canWrite(ResourceResolver caller) {
        Session session = caller.adaptTo(Session.class);
        if (session == null) {
            return false;
        }
        try {
            return session.hasPermission("/conf/dept-addons/component-inventory", Session.ACTION_ADD_NODE + "," + Session.ACTION_SET_PROPERTY);
        } catch (javax.jcr.RepositoryException e) {
            LOG.warn("The permission check failed", e);
            return false;
        }
    }

    /**
     * True when the caller holds the replicate privilege on the library's parent folder. The refresh publishes as a service
     * user, so the person who switches publishing on or off, or starts a run that publishes, must have that right themselves.
     */
    static boolean canReplicate(ResourceResolver caller, String path) {
        Session session = caller.adaptTo(Session.class);
        if (session == null) {
            return false;
        }
        try {
            AccessControlManager acm = session.getAccessControlManager();
            Privilege replicate = acm.privilegeFromName("crx:replicate");
            return acm.hasPrivileges(path, new Privilege[] {replicate});
        } catch (RepositoryException e) {
            LOG.warn("The replicate permission check failed for {}", path, e);
            return false;
        }
    }

    private static List<Object> issuesJson(List<ValidationIssue> issues) {
        List<Object> out = new ArrayList<Object>();
        for (ValidationIssue i : issues) {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("field", i.field);
            m.put("code", i.code);
            m.put("message", i.message);
            out.add(m);
        }
        return out;
    }

    private static Map<String, Object> error(String message) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("error", message);
        return m;
    }

    private static void write(SlingHttpServletResponse response, int status, Map<String, Object> body) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(Json.write(body));
    }
}
