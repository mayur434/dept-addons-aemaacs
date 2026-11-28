package com.dept.addons.core.inventory.console;

import com.day.cq.replication.ReplicationActionType;
import com.day.cq.replication.ReplicationException;
import com.day.cq.replication.Replicator;
import com.dept.addons.core.inventory.cron.ScheduleCheck;
import com.dept.addons.core.inventory.refresh.RefreshJob;
import com.dept.addons.core.inventory.refresh.RunRecord;
import com.dept.addons.core.inventory.refresh.RunRecords;
import com.dept.addons.core.inventory.refresh.ScheduleService;
import com.dept.addons.core.inventory.settings.InventorySettings;
import com.dept.addons.core.inventory.settings.SettingsJson;
import com.dept.addons.core.inventory.settings.RepositoryCheck;
import com.dept.addons.core.inventory.settings.SettingsValidator;
import com.dept.addons.core.inventory.settings.ValidationIssue;
import com.dept.addons.core.inventory.snapshot.Json;
import com.dept.addons.core.inventory.template.TemplateUpdater;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.jcr.Session;
import javax.servlet.Servlet;
import org.apache.sling.api.SlingHttpServletRequest;
import org.apache.sling.api.SlingHttpServletResponse;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.servlets.SlingAllMethodsServlet;
import org.apache.sling.event.jobs.Job;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.event.jobs.ScheduledJobInfo;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Component Library Setup console's API, bound to a resource type (not a path), Author only (it needs the
 * configuration that exists only under {@code config.author}).
 *
 * <ul>
 *   <li>{@code GET .settings.json}: the saved settings, their validation result and what the form needs to know;</li>
 *   <li>{@code GET .schedule.json?cron=..}: whether an expression is acceptable and its next three runs;</li>
 *   <li>{@code GET .resolve.json?project=..}: the folders that belong to a project by the naming convention, whether each
 *       exists, and look-alikes where one is missing (the console fills its pickers from this);</li>
 *   <li>{@code POST .validate.json} with {@code payload}: every problem with the settings, including folders that do not exist,
 *       without saving;</li>
 *   <li>{@code POST .save.json} with {@code payload} (JSON) and the usual CSRF token: validates, saves, reschedules the
 *       refresh and, when the publish switch changed, queues the (un)publish;</li>
 *   <li>{@code POST .defer.json}: while Refresh now is locked, asks for one refresh to start by itself when it opens (it is dropped
 *       if a refresh runs first); {@code POST .defer-cancel.json} withdraws the request;</li>
 *   <li>{@code POST .run.json}: queues a refresh now (one at a time, and at most once in the configured time, 3 hours by default:
 *       a refusal is a 429 with a {@code Retry-After} header that says what the library already holds and when changes made now will
 *       appear); {@code POST .stop.json?jobId=..} stops one;</li>
 *   <li>{@code GET .status.json}: the running job, the last runs, whether a schedule is active and what Refresh now may do
 *       ({@code manualRefresh});</li>
 *   <li>{@code GET .template.json}: whether the page template on this instance is the shipped one;</li>
 *   <li>{@code POST .update-template.json}: brings the page template and its policies up to the shipped version (a package
 *       install never replaces an existing template), keeping what a project chose, then queues the step that gives the library
 *       page the new areas and, when publishing is on, sends the template and the page to Publish.</li>
 * </ul>
 *
 * Settings are written as the caller, so repository permissions decide who may save. The "folder exists" checks also run as the
 * caller: only what the person can read counts as existing, which is why the messages say "or you may not read it". The project list
 * the picker offers comes from the read-only service user, so a person who cannot read a project's folders sees the project there
 * and is told so when they pick it. Give people who set up projects read access to those folders.
 */
@Component(service = Servlet.class, configurationPolicy = ConfigurationPolicy.REQUIRE, property = {
        // Plain OSGi properties, not @SlingServletResourceTypes: that annotation is not in the AEM 6.5 or 6.6 API jars.
        "sling.servlet.resourceTypes=dept-addons/consoles/api",
        "sling.servlet.methods=GET",
        "sling.servlet.methods=POST",
        "sling.servlet.selectors=settings",
        "sling.servlet.selectors=resolve",
        "sling.servlet.selectors=validate",
        "sling.servlet.selectors=schedule",
        "sling.servlet.selectors=save",
        "sling.servlet.selectors=run",
        "sling.servlet.selectors=defer",
        "sling.servlet.selectors=defer-cancel",
        "sling.servlet.selectors=stop",
        "sling.servlet.selectors=status",
        "sling.servlet.selectors=manual",
        "sling.servlet.selectors=template",
        "sling.servlet.selectors=update-template",
        "sling.servlet.extensions=json"
})
@Designate(ocd = InventoryConsoleServlet.Config.class)
public class InventoryConsoleServlet extends SlingAllMethodsServlet {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = LoggerFactory.getLogger(InventoryConsoleServlet.class);

    /** Makes the check of the limit and the record of the accepted run one step, so two presses at once cannot both pass. */
    private static final Object RUN_LOCK = DeferredRefresh.LOCK;

    @ObjectClassDefinition(name = "DEPT Addons - Component Library console",
            description = "The console of the component library. Author only.")
    public @interface Config {
        @AttributeDefinition(name = "Minutes between manual refreshes",
                description = "Refresh now is accepted at most once in this time, to protect the performance of the server. Default 180 (3 hours). "
                        + "A text, so an environment variable placeholder can fill it. 0 means no limit and is for local development only. "
                        + "The automatic refresh is not affected.")
        String manualRefreshMinutes() default "180";
    }

    private volatile int manualMinutes = ManualRefreshGuard.DEFAULT_MINUTES;

    @Activate
    void activate(Config config) {
        String text = config.manualRefreshMinutes();
        manualMinutes = ManualRefreshGuard.parseMinutes(text);
        if (manualMinutes == 0) {
            LOG.warn("Manual refreshes are not limited (manualRefreshMinutes is 0). Use this for local development only.");
        } else {
            LOG.info("Refresh now is accepted once every {} minutes", Integer.valueOf(manualMinutes));
        }
        if (text != null && !text.trim().isEmpty() && !text.trim().equals(String.valueOf(manualMinutes))) {
            LOG.warn("The setting manualRefreshMinutes ('{}') is not a usable number; {} minutes are used", text, Integer.valueOf(manualMinutes));
        }
    }

    @Reference
    private transient JobManager jobManager;

    @Reference
    private transient Replicator replicator;

    @Override
    protected void doGet(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        String selector = request.getRequestPathInfo().getSelectorString();
        if ("settings".equals(selector)) {
            settings(request, response);
        } else if ("schedule".equals(selector)) {
            schedule(request, response);
        } else if ("status".equals(selector)) {
            status(request, response);
        } else if ("resolve".equals(selector)) {
            resolve(request, response);
        } else if ("template".equals(selector)) {
            templateStatus(request, response);
        } else if ("manual".equals(selector)) {
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("html", ConsoleManual.html());
            write(response, 200, body);
        } else {
            write(response, 404, error("Unknown request"));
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
        if ("validate".equals(selector)) {
            validate(request, response);
            return;
        }
        if ("update-template".equals(selector)) {
            updateTemplate(request, response);
            return;
        }
        if ("defer".equals(selector)) {
            defer(request, response);
            return;
        }
        if ("defer-cancel".equals(selector)) {
            deferCancel(request, response);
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
            write(response, 400, error("No settings were sent."));
            return;
        }
        InventorySettings parsed;
        try {
            parsed = SettingsJson.parse(payload);
        } catch (SettingsJson.BadRequest e) {
            write(response, 400, error(e.getMessage()));
            return;
        }
        List<ValidationIssue> issues = allIssues(parsed, caller);
        if (!issues.isEmpty()) {
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("saved", Boolean.FALSE);
            body.put("issues", issuesJson(issues));
            write(response, 422, body);
            return;
        }
        InventorySettings before = SettingsStore.load(caller);
        boolean publishChanged = before.publishEnabled != parsed.publishEnabled;
        if (publishChanged && !canReplicate(replicator, caller, parsed.pageParentPath)) {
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
            write(response, 500, error("The settings could not be saved. Ask an administrator to check the server log."));
        }
    }

    /** Shape problems and missing folders together, for save and for the console's live validation. */
    static List<ValidationIssue> allIssues(InventorySettings s, ResourceResolver caller) {
        List<ValidationIssue> issues = new ArrayList<ValidationIssue>(SettingsValidator.validate(s, ZoneId.systemDefault(), Instant.now()));
        issues.addAll(RepositoryCheck.check(caller, s));
        return issues;
    }

    private void validate(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        String payload = request.getParameter("payload");
        if (payload == null || payload.isEmpty()) {
            write(response, 400, error("No settings were sent."));
            return;
        }
        InventorySettings parsed;
        try {
            parsed = SettingsJson.parse(payload);
        } catch (SettingsJson.BadRequest e) {
            write(response, 400, error(e.getMessage()));
            return;
        }
        List<ValidationIssue> issues = allIssues(parsed, request.getResourceResolver());
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("valid", Boolean.valueOf(issues.isEmpty()));
        body.put("issues", issuesJson(issues));
        write(response, 200, body);
    }

    private void resolve(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        ProjectResolution r = ProjectResolution.of(request.getResourceResolver(), request.getParameter("project"));
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("project", r.project);
        body.put("valid", Boolean.valueOf(r.valid));
        body.put("message", r.message);
        if (r.valid) {
            Map<String, Object> components = new LinkedHashMap<String, Object>();
            components.put("path", r.componentRoot);
            components.put("exists", Boolean.valueOf(r.componentRootExists));
            components.put("hasComponents", Boolean.valueOf(r.hasComponents));
            body.put("components", components);
            body.put("content", folderJson(r.content));
            body.put("dam", folderJson(r.dam));
            body.put("conf", folderJson(r.conf));
        }
        write(response, 200, body);
    }

    private static Map<String, Object> folderJson(ProjectResolution.Folder f) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("path", f.path);
        m.put("exists", Boolean.valueOf(f.exists));
        m.put("candidates", new ArrayList<Object>(f.candidates));
        return m;
    }

    private void settings(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        ResourceResolver caller = request.getResourceResolver();
        InventorySettings s = SettingsStore.load(caller);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("settings", SettingsJson.toDto(s));
        // A fresh install has nothing selected and says so; the form shows these without blocking the first save.
        body.put("issues", issuesJson(allIssues(s, caller)));
        Map<String, Object> server = new LinkedHashMap<String, Object>();
        server.put("zone", ZoneId.systemDefault().getId());
        server.put("minRefreshMinutes", Long.valueOf(SettingsValidator.MIN_REFRESH_INTERVAL.toMinutes()));
        body.put("server", server);
        body.put("canWrite", Boolean.valueOf(canWrite(caller)));
        write(response, 200, body);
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
            body.put("error", "Save your settings first. They must be valid.");
            body.put("issues", issuesJson(issues));
            write(response, 422, body);
            return;
        }
        if (saved.publishEnabled && !canReplicate(replicator, caller, saved.pageParentPath)) {
            write(response, 403, error("Publishing is on, and you do not have permission to publish."));
            return;
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        synchronized (RUN_LOCK) {
            // A request that started before another one was accepted would still see the repository as it was then (a session
            // refreshes itself only about once a second); the record of the accepted run must be seen, so look again first.
            caller.refresh();
            Instant now = Instant.now();
            ManualRefreshState.Snapshot snap = ManualRefreshState.snapshot(caller);
            ManualRefreshState.Marker last = snap.marker;
            ManualRefreshInfo info = manualInfo(caller, now, snap);
            if (!info.decision.allowed) {
                ZoneId zone = ZoneId.systemDefault();
                body.put("started", Boolean.FALSE);
                body.put("error", info.message(zone));
                body.put("manualRefresh", info.toJson(zone));
                response.setHeader("Retry-After", String.valueOf(info.decision.retryAfterSeconds));
                write(response, 429, body);
                return;
            }
            if (isBusy()) {
                write(response, 409, error("A refresh is already running or waiting for its turn."));
                return;
            }
            try {
                ManualRefreshState.write(caller, now, caller.getUserID());
            } catch (PersistenceException e) {
                LOG.error("The time of the manual refresh could not be recorded", e);
                write(response, 500, error("The refresh was not started: its time could not be recorded. Ask an administrator to check the server log."));
                return;
            }
            Job job = null;
            try {
                job = queue(caller, null);
            } finally {
                if (job == null) {
                    ManualRefreshState.restore(caller, last); // nothing was queued, so the window is not used up
                }
            }
            if (job == null) {
                write(response, 500, error("The refresh could not be queued. Ask an administrator to check the server log."));
                return;
            }
            clearWaiting(caller, now);
            body.put("started", Boolean.TRUE);
            body.put("jobId", job.getId());
            write(response, 200, body);
        }
    }

    /** A refresh by hand makes a waiting refresh unnecessary: it is dropped, and its scheduled job removed. */
    private void clearWaiting(ResourceResolver caller, Instant now) {
        try {
            ManualRefreshState.Pending pending = ManualRefreshState.pending(caller);
            unscheduleWaiting();
            if (pending != null) {
                ManualRefreshState.finish(caller, new ManualRefreshState.Outcome("skipped", now, now, "manual", null));
            }
        } catch (PersistenceException | RuntimeException e) {
            // the waiting request then finds a refresh that started after it and drops itself at its due time
            LOG.warn("The waiting refresh could not be cleared after a manual refresh", e);
            caller.revert();
        }
    }

    private void unscheduleWaiting() {
        for (ScheduledJobInfo info : jobManager.getScheduledJobs(DeferredRefresh.TOPIC, 100)) {
            info.unschedule();
        }
    }

    /**
     * Asks for one refresh to start by itself when Refresh now opens. It is the one manual refresh the window allows, so it adds no
     * load beyond the limit; it needs the same rights as Refresh now, and it is dropped at its due time if a refresh of any kind
     * started after it was requested.
     */
    private void defer(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        ResourceResolver caller = request.getResourceResolver();
        if (!canWrite(caller)) {
            write(response, 403, error("You do not have permission to run the refresh."));
            return;
        }
        InventorySettings saved = SettingsStore.load(caller);
        List<ValidationIssue> issues = SettingsValidator.validate(saved, ZoneId.systemDefault(), Instant.now());
        if (!issues.isEmpty()) {
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("queued", Boolean.FALSE);
            body.put("error", "Save your settings first. They must be valid.");
            body.put("issues", issuesJson(issues));
            write(response, 422, body);
            return;
        }
        if (saved.publishEnabled && !canReplicate(replicator, caller, saved.pageParentPath)) {
            write(response, 403, error("Publishing is on, and you do not have permission to publish."));
            return;
        }
        synchronized (RUN_LOCK) {
            caller.refresh();
            Instant now = Instant.now();
            ManualRefreshState.Snapshot snap = ManualRefreshState.snapshot(caller);
            ManualRefreshInfo info = manualInfo(caller, now, snap);
            ZoneId zone = ZoneId.systemDefault();
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("manualRefresh", info.toJson(zone));
            if (info.decision.allowed) {
                body.put("queued", Boolean.FALSE);
                body.put("error", "Refresh now is available, so there is nothing to wait for. Press Refresh now.");
                write(response, 409, body);
                return;
            }
            if (snap.pending != null) {
                body.put("queued", Boolean.FALSE);
                body.put("error", "A refresh is already waiting and will start by itself. " + info.message(zone));
                write(response, 409, body);
                return;
            }
            Instant runAt = DeferredRefresh.dueAt(info.decision.nextAllowedAt);
            String requestId = java.util.UUID.randomUUID().toString();
            Map<String, Object> props = new java.util.HashMap<String, Object>();
            props.put("requestId", requestId);
            props.put("requestedBy", caller.getUserID());
            List<String> errors = new ArrayList<String>();
            ScheduledJobInfo scheduled = jobManager.createJob(DeferredRefresh.TOPIC).properties(props).schedule().at(java.util.Date.from(runAt)).add(errors);
            if (scheduled == null || !errors.isEmpty()) {
                LOG.error("The waiting refresh could not be scheduled: {}", errors);
                write(response, 500, error("The refresh could not be scheduled. Ask an administrator to check the server log."));
                return;
            }
            try {
                ManualRefreshState.setPending(caller, new ManualRefreshState.Pending(requestId, caller.getUserID(), now, runAt));
            } catch (PersistenceException e) {
                LOG.error("The waiting refresh could not be recorded", e);
                caller.revert();
                scheduled.unschedule();
                write(response, 500, error("The refresh could not be scheduled: it could not be recorded. Ask an administrator to check the server log."));
                return;
            }
            LOG.info("{} asked for a refresh when Refresh now opens: due at {}", caller.getUserID(), runAt);
            body.put("queued", Boolean.TRUE);
            body.put("runAt", runAt.toString());
            body.put("manualRefresh", manualInfo(caller, now, ManualRefreshState.snapshot(caller)).toJson(zone));
            write(response, 200, body);
        }
    }

    /** Withdraws a waiting refresh. Safe to repeat: when nothing is waiting it says so and changes nothing. */
    private void deferCancel(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        ResourceResolver caller = request.getResourceResolver();
        if (!canWrite(caller)) {
            write(response, 403, error("You do not have permission to run the refresh."));
            return;
        }
        synchronized (RUN_LOCK) {
            caller.refresh();
            Instant now = Instant.now();
            ManualRefreshState.Pending pending = ManualRefreshState.pending(caller);
            unscheduleWaiting();
            if (pending != null) {
                try {
                    ManualRefreshState.finish(caller, ManualRefreshState.Outcome.of("cancelled", now));
                } catch (PersistenceException e) {
                    LOG.error("The waiting refresh could not be cancelled", e);
                    caller.revert();
                    write(response, 500, error("The waiting refresh could not be cancelled. Ask an administrator to check the server log."));
                    return;
                }
                LOG.info("{} cancelled the waiting refresh", caller.getUserID());
            }
            Map<String, Object> body = new LinkedHashMap<String, Object>();
            body.put("cancelled", Boolean.valueOf(pending != null));
            body.put("manualRefresh", manualInfo(caller, now, ManualRefreshState.snapshot(caller)).toJson(ZoneId.systemDefault()));
            write(response, 200, body);
        }
    }

    /** What Refresh now may do now and why, from the record of the last manual refresh, the run history and the schedule. */
    private ManualRefreshInfo manualInfo(ResourceResolver caller, Instant now, ManualRefreshState.Snapshot snap) {
        ManualRefreshState.Marker last = snap.marker;
        int minutes = manualMinutes;
        ManualRefreshGuard.Decision decision = ManualRefreshGuard.decide(now, last == null ? null : last.at, Duration.ofMinutes(minutes));
        Instant lastRefreshAt = null;
        String lastTrigger = null;
        String lastBy = null;
        for (RunRecord r : RunRecords.newest(jobManager.findJobs(JobManager.QueryType.HISTORY, RefreshJob.TOPIC, 50), 50)) {
            if (r.snapshotWritten && RunRecord.SUCCEEDED.equals(r.state) && r.startedAt != null) {
                try {
                    lastRefreshAt = Instant.parse(r.startedAt);
                    lastTrigger = r.trigger;
                    lastBy = r.requestedBy;
                    break;
                } catch (java.time.format.DateTimeParseException ignored) {
                    // a record without a usable time cannot say when the library was current; look at the one before
                }
            }
        }
        Instant nextScheduled = null;
        if (ScheduleService.isScheduled(jobManager)) {
            InventorySettings saved = SettingsStore.load(caller);
            if (saved.schedule.enabled) {
                ScheduleCheck c = ScheduleCheck.check(saved.schedule.cron, ZoneId.systemDefault(), now, SettingsValidator.MIN_REFRESH_INTERVAL, 1);
                if (c.isValid() && !c.nextRuns().isEmpty()) {
                    nextScheduled = c.nextRuns().get(0).toInstant();
                }
            }
        }
        return new ManualRefreshInfo(minutes, now, decision, last == null ? null : last.at, last == null ? null : last.by, lastRefreshAt, lastTrigger,
                lastBy, nextScheduled, snap.pending, snap.outcome);
    }

    private void templateStatus(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        ResourceResolver caller = request.getResourceResolver();
        TemplateUpdater.Status status = TemplateUpdater.status(caller);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("exists", Boolean.valueOf(status.exists));
        body.put("installed", Long.valueOf(status.installed));
        body.put("shipped", Long.valueOf(status.shipped));
        body.put("upToDate", Boolean.valueOf(status.upToDate()));
        body.put("canUpdate", Boolean.valueOf(canUpdateTemplate(caller)));
        write(response, 200, body);
    }

    private void updateTemplate(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        ResourceResolver caller = request.getResourceResolver();
        if (!canUpdateTemplate(caller)) {
            write(response, 403, error("You do not have permission to change the page template."));
            return;
        }
        InventorySettings saved = SettingsStore.load(caller);
        if (saved.publishEnabled && !canPublishTemplateUpdate(replicator, caller, saved.pageParentPath)) {
            write(response, 403, error("Publishing is on, and you do not have permission to publish the template and the library page."));
            return;
        }
        if (isBusy()) {
            write(response, 409, error("A refresh is already running or waiting for its turn. Try again when it is done."));
            return;
        }
        TemplateUpdater.Result result;
        try {
            result = TemplateUpdater.update(caller);
        } catch (PersistenceException | RuntimeException e) {
            LOG.error("The page template could not be updated", e);
            caller.revert(); // the backup and the changes are one save, so nothing is half done
            write(response, 500, error("The page template could not be updated, and nothing was changed. " + e.getMessage()));
            return;
        }
        LOG.info("Page template updated by {} from version {} to {} (backup {})", caller.getUserID(), result.from, result.to, result.backup);
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("updated", Boolean.TRUE);
        body.put("from", Long.valueOf(result.from));
        body.put("to", Long.valueOf(result.to));
        body.put("backup", result.backup);
        body.put("replaced", new ArrayList<Object>(result.replaced));
        body.put("kept", new ArrayList<Object>(result.kept));
        // The library page gets the new areas, and Publish the template, only when the settings say where the page is.
        boolean followUp = SettingsValidator.validate(saved, ZoneId.systemDefault(), Instant.now()).isEmpty();
        body.put("followUp", Boolean.valueOf(followUp));
        if (followUp) {
            body.put("jobId", queue(caller, RefreshJob.APPLY_TEMPLATE).getId());
        }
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

    private void status(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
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
        body.put("runs", RunRecords.newest(jobManager.findJobs(JobManager.QueryType.HISTORY, RefreshJob.TOPIC, 20), 5));
        ResourceResolver caller = request.getResourceResolver();
        body.put("manualRefresh", manualInfo(caller, Instant.now(), ManualRefreshState.snapshot(caller)).toJson(ZoneId.systemDefault()));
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
     * True when the caller may publish what the step after a template update publishes: the template and its policies, and the library
     * page. That step runs as the service user, so the person must have both rights, as for Refresh now. The administrators group has
     * every right on /conf/dept-addons, so the template alone would not be a reason to refuse; the page under /content is.
     */
    static boolean canPublishTemplateUpdate(Replicator replicator, ResourceResolver caller, String pageParentPath) {
        return canReplicate(replicator, caller, TemplateUpdater.TEMPLATE) && canReplicate(replicator, caller, pageParentPath);
    }

    /** True when the caller may change the template, its policies and the place where the saved copies go. */
    static boolean canUpdateTemplate(ResourceResolver caller) {
        Session session = caller.adaptTo(Session.class);
        if (session == null) {
            return false;
        }
        String actions = Session.ACTION_ADD_NODE + "," + Session.ACTION_SET_PROPERTY + "," + Session.ACTION_REMOVE;
        try {
            return session.hasPermission(TemplateUpdater.TEMPLATE, actions) && session.hasPermission(TemplateUpdater.POLICIES, actions)
                    && session.hasPermission(SettingsStore.ROOT, Session.ACTION_ADD_NODE + "," + Session.ACTION_SET_PROPERTY);
        } catch (javax.jcr.RepositoryException e) {
            LOG.warn("The permission check failed", e);
            return false;
        }
    }

    /**
     * True when the caller may activate the library's parent folder, asked of the replication API itself. The refresh publishes as
     * a service user, so the person who switches publishing on or off, or starts a run that publishes, must have that right.
     */
    static boolean canReplicate(Replicator replicator, ResourceResolver caller, String path) {
        Session session = caller.adaptTo(Session.class);
        if (session == null) {
            return false;
        }
        try {
            replicator.checkPermission(session, ReplicationActionType.ACTIVATE, path);
            return true;
        } catch (ReplicationException e) {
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
