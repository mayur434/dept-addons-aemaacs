package com.dept.addons.core.audit.web;

import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.AuditPause;
import com.dept.addons.core.audit.AuditRunCap;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.AuditScheduleRules;
import com.dept.addons.core.audit.AuditServiceAccess;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.audit.ScheduleWindow;
import com.dept.addons.core.audit.job.RepeatingAudit;
import com.dept.addons.core.audit.mail.EmailSetup;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.common.platform.RunModes;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.servlet.Servlet;
import org.apache.sling.api.SlingHttpServletRequest;
import org.apache.sling.api.SlingHttpServletResponse;
import org.apache.sling.api.resource.LoginException;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;
import org.apache.sling.api.servlets.SlingAllMethodsServlet;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.settings.SlingSettingsService;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;

/**
 * The console's API, bound to {@code /apps/dept-addons/consoles/audit-api}. It decides who may ask what and hands each
 * request to the class that answers it. Every answer is JSON.
 *
 * <p>For every audit group (administrators, technical readers, business readers):
 * <ul>
 *   <li>{@code GET .context.json}: whether the audit is on here, the caller's roles and, when off, how to switch it on;</li>
 *   <li>{@code GET .runs.json}: the stored runs (the administrators also get the run limit and a pause);</li>
 *   <li>{@code GET .run.json?runId=}: one run with what it read and its summary.</li>
 * </ul>
 * Business readers never get a repository path, a resource type or a file to download.
 *
 * <p>For the audit administrators only:
 * <ul>
 *   <li>{@code GET .projects.json}: the projects the caller can read, with their folders and component counts;</li>
 *   <li>{@code POST .validate.json}: the parameters of a start; answers what is wrong with them ({@code issues}, each with
 *       its field and, for a folder, its path), what to show under each folder with the closest existing folders
 *       ({@code folders}), where a chosen project without a folder of its own name may live ({@code missing}), the next time
 *       a run can be scheduled ({@code nextSlot}), whether a run may start now and the newest successful report of the same
 *       projects and folders ({@code latestReport}). Nothing is stored;</li>
 *   <li>{@code POST .start.json}: {@code project} (repeated), {@code contentRoot} (repeated),
 *       {@code experienceFragmentRoot} (repeated; fragments are part of the report when one is given); {@code when=schedule}
 *       with {@code scheduledDate} (yyyy-MM-dd) and {@code scheduledTime} (HH:mm) in the environment's time zone schedules the
 *       run once. Every run is the full audit; no other choice is read, and {@code reuse} is refused. Answers 202 with the run
 *       id; 400 with the problems; 409 while paused, while another run is queued or running, while the same projects and
 *       folders are being audited or one run is already scheduled; 429 with {@code Retry-After} when the run limit is used
 *       up;</li>
 *   <li>{@code POST .stop.json}: {@code runId}; stops a run, or cancels a scheduled one;</li>
 *   <li>{@code POST .delete.json}: {@code runId} of a finished run; the clean-up job removes it in the background;</li>
 *   <li>{@code POST .resume.json}: lets audits run again after a pause;</li>
 *   <li>{@code GET .settings.json}: the settings, whether email is set up, and a few facts of this environment;</li>
 *   <li>{@code POST .check.json} and {@code .save.json}: {@code version}, {@code keepRuns}, {@code keepDays},
 *       {@code emailEnabled}, {@code emailRecipients} (one address per line); a field that is not sent keeps its saved value.
 *       Check also says what is wrong with each address ({@code recipients}). Save answers 400 with the problems, or 409 when
 *       someone else saved meanwhile.</li>
 * </ul>
 *
 * While the audit is switched off every GET answers 200 with {@code enabled: false} and every POST 503. People in none of the
 * groups get 403. No request parameter can switch a check off. The run limit answered here is a courtesy; the prepare stage
 * decides.
 */
@Component(service = Servlet.class, configurationPolicy = ConfigurationPolicy.REQUIRE, property = {
        "sling.servlet.resourceTypes=dept-addons/audit/api",
        "sling.servlet.methods=GET",
        "sling.servlet.methods=POST",
        "sling.servlet.selectors=context",
        "sling.servlet.selectors=projects",
        "sling.servlet.selectors=runs",
        "sling.servlet.selectors=run",
        "sling.servlet.selectors=validate",
        "sling.servlet.selectors=start",
        "sling.servlet.selectors=stop",
        "sling.servlet.selectors=delete",
        "sling.servlet.selectors=resume",
        "sling.servlet.selectors=settings",
        "sling.servlet.selectors=check",
        "sling.servlet.selectors=save",
        "sling.servlet.extensions=json"
})
public class AuditApiServlet extends SlingAllMethodsServlet {

    static final String OFF = "Component Audit is not available on this environment.";
    static final String NO_ACCESS = "You do not have permission to use Component Audit.";
    static final String ADMINS_ONLY = "Only audit administrators can do this.";
    private static final String UNKNOWN = "Unknown request";

    private static final Set<String> READER_VIEWS = new HashSet<String>(Arrays.asList("context", "runs", "run"));
    private static final Set<String> ADMIN_VIEWS = new HashSet<String>(Arrays.asList("projects", "settings"));
    private static final Set<String> ACTIONS = new HashSet<String>(Arrays.asList("validate", "start", "stop", "delete", "resume",
            "check", "save"));

    private static final long serialVersionUID = 1L;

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

    @Reference
    private transient EmailSetup emailSetup;

    @Reference
    private transient SlingSettingsService slingSettings;

    @Reference(cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC,
            policyOption = ReferencePolicyOption.GREEDY)
    private transient volatile List<RepeatingAudit> repeating;

    @Override
    protected void doGet(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        String view = request.getRequestPathInfo().getSelectorString();
        if (view == null || !(READER_VIEWS.contains(view) || ADMIN_VIEWS.contains(view))) {
            Responses.message(response, 404, UNKNOWN);
            return;
        }
        try {
            Access access = Access.of(request.getResourceResolver());
            if (!allowed(response, access, ADMIN_VIEWS.contains(view))) {
                return;
            }
            if (!status.isEnabled()) {
                Responses.write(response, 200, off(access));
                return;
            }
            get(view, access, request, response);
        } catch (LoginException | PersistenceException | RuntimeException | LinkageError e) {
            Responses.unexpected(response, e);
        }
    }

    private void get(String view, Access access, SlingHttpServletRequest request, SlingHttpServletResponse response)
            throws IOException, LoginException, PersistenceException {
        switch (view) {
            case "projects":
                Map<String, Object> choices = NewRunApi.choices(request.getResourceResolver());
                choices.put("schedule", describe(scheduleRules.get(), Instant.now()));
                Responses.write(response, 200, choices);
                return;
            case "settings":
                try (ResourceResolver service = AuditServiceAccess.open(resolverFactory)) {
                    new SettingsApi(emailSetup).read(request, response, SettingsApi.environment(service, runCap.get(), runtime,
                            scheduleRules.get().describe(), RunModes.isProduction(slingSettings), repeatingAudits(), Instant.now()));
                }
                return;
            case "context":
                Map<String, Object> context = Responses.body();
                context.put("enabled", Boolean.TRUE);
                context.put("roles", roles(access));
                context.put("schedule", describe(scheduleRules.get(), Instant.now()));
                Responses.write(response, 200, context);
                return;
            default:
                try (ResourceResolver service = AuditServiceAccess.open(resolverFactory)) {
                    if ("run".equals(view)) {
                        AuditRun run = RunStore.find(service, request.getParameter("runId"));
                        if (run == null) {
                            Responses.message(response, 404, "There is no such run.");
                        } else {
                            Responses.write(response, 200, new RunViews(service, access).detail(run));
                        }
                    } else {
                        Responses.write(response, 200, runs(service, access));
                    }
                }
        }
    }

    private List<RepeatingAudit> repeatingAudits() {
        List<RepeatingAudit> current = repeating;
        return current == null ? Collections.<RepeatingAudit>emptyList() : current;
    }

    private Map<String, Object> runs(ResourceResolver service, Access access) {
        Map<String, Object> body = Responses.body();
        body.put("enabled", Boolean.TRUE);
        body.put("roles", roles(access));
        body.put("schedule", describe(scheduleRules.get(), Instant.now()));
        if (access.admin) {
            RunCap cap = runCap.get();
            AuditGate.State gate = AuditGate.state(service, cap, runtime.staleAfter(), Instant.now());
            body.put("limit", cap.describe());
            body.put("runsLeft", Integer.valueOf(gate.runsLeft));
            body.put("nextAllowedAt", Responses.iso(gate.nextAllowedAt));
            body.put("activeRunId", gate.activeRunId);
            body.put("pause", describe(AuditPause.read(service)));
        }
        RunViews views = new RunViews(service, access);
        List<Object> runs = new ArrayList<Object>();
        for (AuditRun run : RunStore.list(service)) {
            runs.add(views.summaryLine(run));
        }
        body.put("runs", runs);
        return body;
    }

    @Override
    protected void doPost(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        String action = request.getRequestPathInfo().getSelectorString();
        if (action == null || !ACTIONS.contains(action)) {
            Responses.message(response, 404, UNKNOWN);
            return;
        }
        try {
            // every action changes something or reads what only administrators may know
            if (!allowed(response, Access.of(request.getResourceResolver()), true)) {
                return;
            }
            if (!status.isEnabled()) {
                Responses.message(response, 503, OFF);
                return;
            }
            try (ResourceResolver service = AuditServiceAccess.open(resolverFactory)) {
                post(action, request, response, service);
            }
        } catch (LoginException | PersistenceException | RuntimeException | LinkageError e) {
            Responses.unexpected(response, e);
        }
    }

    private void post(String action, SlingHttpServletRequest request, SlingHttpServletResponse response, ResourceResolver service)
            throws IOException, PersistenceException {
        NewRunApi newRun = new NewRunApi(jobManager, runCap.get(), runtime, scheduleRules.get());
        RunActions runs = new RunActions(jobManager);
        SettingsApi settings = new SettingsApi(emailSetup);
        switch (action) {
            case "check":
                settings.check(request, response);
                return;
            case "save":
                settings.save(request, response);
                return;
            case "validate":
                newRun.validate(request, response, service);
                return;
            case "start":
                newRun.start(request, response, service);
                return;
            case "stop":
                runs.stop(request, response, service);
                return;
            case "delete":
                runs.delete(request, response, service);
                return;
            default:
                runs.resume(request, response, service);
        }
    }

    private static boolean allowed(SlingHttpServletResponse response, Access access, boolean adminsOnly) throws IOException {
        if (!access.any()) {
            Responses.message(response, 403, NO_ACCESS);
            return false;
        }
        if (adminsOnly && !access.admin) {
            Responses.message(response, 403, ADMINS_ONLY);
            return false;
        }
        return true;
    }

    private static Map<String, Object> roles(Access access) {
        Map<String, Object> roles = Responses.body();
        roles.put("admin", Boolean.valueOf(access.admin));
        roles.put("technical", Boolean.valueOf(access.technical()));
        roles.put("business", Boolean.valueOf(access.businessFile()));
        return roles;
    }

    /** What the console shows while the audit is switched off; the steps are for administrators only. */
    private Map<String, Object> off(Access access) {
        Map<String, Object> body = Responses.message(OFF);
        body.put("enabled", Boolean.FALSE);
        body.put("roles", roles(access));
        if (access.admin) {
            body.put("steps", steps(status.switchOnSteps()));
        }
        return body;
    }

    private static List<String> steps(AuditStatus.SwitchOnSteps how) {
        String configuration = "set the OSGi configuration " + AuditStatus.CONFIGURATION + " with enabled = true "
                + "(in your project's configuration package, or in the Web Console).";
        switch (how) {
            case CLOUD_MANAGER_VARIABLE:
                return Arrays.asList(
                        "In Cloud Manager, open your program, then Environments, then this environment, then Configuration.",
                        "Add the variable " + AuditStatus.VARIABLE + " with the value true (type Variable, service Author).",
                        "Save, and wait until Cloud Manager has finished updating the environment.",
                        "Reload this page.");
            case ENVIRONMENT_VARIABLE_OR_OSGI:
                return Arrays.asList(
                        "Either set the environment variable " + AuditStatus.VARIABLE + " to true for the Java process of this "
                                + "Author and restart AEM,",
                        "or " + configuration,
                        "Reload this page.");
            default:
                return Arrays.asList(
                        "This instance does not read environment variables into configurations, so " + configuration,
                        "Reload this page.");
        }
    }

    private static Map<String, Object> describe(AuditPause.State pause) {
        if (!pause.paused) {
            return null;
        }
        Map<String, Object> out = Responses.body();
        out.put("since", Responses.iso(pause.since));
        List<Object> failures = new ArrayList<Object>();
        for (AuditPause.Failure failure : pause.failures) {
            Map<String, Object> one = Responses.body();
            one.put("runId", failure.runId);
            one.put("at", Responses.iso(failure.at));
            one.put("message", failure.message);
            failures.add(one);
        }
        out.put("failures", failures);
        return out;
    }

    private static Map<String, Object> describe(ScheduleWindow window, Instant now) {
        Map<String, Object> out = Responses.body();
        out.put("zone", window.getZone().getId());
        out.put("zoneName", window.zoneName());
        out.put("allowed", window.describe());
        out.put("today", now.atZone(window.getZone()).toLocalDate().toString());
        out.put("lastDay", now.atZone(window.getZone()).toLocalDate().plusDays(ScheduleWindow.DAYS_AHEAD).toString());
        return out;
    }
}
