package com.dept.addons.core.audit.web;

import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.audit.job.RepeatingAudit;
import com.dept.addons.core.audit.mail.EmailSetup;
import com.dept.addons.core.audit.run.StorageUsage;
import com.dept.addons.core.audit.settings.AuditSettings;
import com.dept.addons.core.audit.settings.AuditSettingsStore;
import com.dept.addons.core.audit.settings.AuditSettingsValidator;
import com.dept.addons.core.audit.settings.InvalidSettingsException;
import com.dept.addons.core.common.settings.VersionedSettings;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.sling.api.SlingHttpServletRequest;
import org.apache.sling.api.SlingHttpServletResponse;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * The "Settings" tab: how long runs are kept and who is emailed, what this environment is set to (read only), and saving. The
 * settings are read and saved with the caller's own resolver, so the repository decides who may; the rules and their words
 * are the settings store's. A field that is not sent keeps its saved value; the saved version must be sent back, so two
 * people cannot overwrite each other.
 */
final class SettingsApi {

    static final String CONFLICT = "Someone else saved these settings after you opened them. Load the latest settings, or save "
            + "yours over them.";
    static final String SAME_NAME = "Another repeating audit has the same name; neither of them starts.";
    private static final String EMAIL_ENABLED = "emailEnabled";
    private static final String RECIPIENTS = "emailRecipients";

    private final EmailSetup email;

    SettingsApi(EmailSetup email) {
        this.email = email;
    }

    /** The settings with everything the tab shows beside them. */
    void read(SlingHttpServletRequest request, SlingHttpServletResponse response, Map<String, Object> environment) throws IOException {
        AuditSettingsStore.Stored stored = AuditSettingsStore.read(request.getResourceResolver());
        AuditSettings settings = stored.settings;
        Map<String, Object> body = Responses.body();
        body.put("enabled", Boolean.TRUE);
        body.put("version", Long.valueOf(stored.version));
        body.put("lastModifiedBy", stored.lastModifiedBy);
        body.put("lastModified", Responses.iso(stored.lastModified));
        Map<String, Object> values = Responses.body();
        values.put("keepRuns", Integer.valueOf(settings.keepRuns));
        values.put("keepDays", Integer.valueOf(settings.keepDays));
        values.put(EMAIL_ENABLED, Boolean.valueOf(settings.emailEnabled));
        values.put(RECIPIENTS, settings.emailRecipients);
        body.put("settings", values);
        body.put("email", describe(email.check()));
        Map<String, Object> limits = Responses.body();
        limits.put("keepRunsMin", Integer.valueOf(AuditSettingsValidator.MIN_KEEP_RUNS));
        limits.put("keepRunsMax", Integer.valueOf(AuditSettingsValidator.MAX_KEEP_RUNS));
        limits.put("keepDaysMin", Integer.valueOf(AuditSettingsValidator.MIN_KEEP_DAYS));
        limits.put("keepDaysMax", Integer.valueOf(AuditSettingsValidator.MAX_KEEP_DAYS));
        limits.put("maxRecipients", Integer.valueOf(AuditSettingsValidator.MAX_RECIPIENTS));
        body.put("limits", limits);
        body.put("environment", environment);
        Responses.write(response, 200, body);
    }

    /** A few facts the server configuration sets for this environment, and how much the audit stores. */
    static Map<String, Object> environment(ResourceResolver service, RunCap cap, AuditRuntime runtime, String scheduleHours,
            boolean production, List<RepeatingAudit> repeating, Instant now) {
        AuditGate.State gate = AuditGate.state(service, cap, runtime.staleAfter(), now);
        Map<String, Object> out = Responses.body();
        out.put("limit", cap.describe());
        out.put("production", Boolean.valueOf(production));
        out.put("runsLeft", Integer.valueOf(gate.runsLeft));
        out.put("nextAllowedAt", Responses.iso(gate.nextAllowedAt));
        out.put("scheduleHours", scheduleHours);
        out.put("repeatingAllowed", Boolean.valueOf(!production));
        out.put("repeating", repeating(repeating));
        StorageUsage storage = StorageUsage.read(service);
        if (storage != null) {
            Map<String, Object> stored = Responses.body();
            stored.put("bytes", Long.valueOf(storage.bytes));
            stored.put("limitBytes", Long.valueOf(storage.limitBytes));
            stored.put("overLimit", Boolean.valueOf(storage.overLimit));
            stored.put("measuredAt", Responses.iso(storage.measuredAt));
            out.put("storage", stored);
        }
        return out;
    }

    /** The repeating audits this environment is configured with, by name: when each starts next, or why it will not. */
    private static List<Object> repeating(List<RepeatingAudit> configured) {
        List<RepeatingAudit> sorted = new ArrayList<RepeatingAudit>(configured);
        Collections.sort(sorted, new Comparator<RepeatingAudit>() {
            @Override
            public int compare(RepeatingAudit a, RepeatingAudit b) {
                return a.getName().compareTo(b.getName());
            }
        });
        Map<String, Integer> names = new HashMap<String, Integer>();
        for (RepeatingAudit audit : sorted) {
            Integer seen = names.get(audit.getName());
            names.put(audit.getName(), Integer.valueOf(seen == null ? 1 : seen.intValue() + 1));
        }
        List<Object> out = new ArrayList<Object>();
        for (RepeatingAudit audit : sorted) {
            boolean twice = names.get(audit.getName()).intValue() > 1;
            Map<String, Object> one = Responses.body();
            one.put("name", audit.getName());
            one.put("projects", audit.getProjects());
            one.put("nextStart", twice ? null : Responses.iso(audit.nextStart()));
            one.put("problem", twice ? SAME_NAME : audit.getProblem());
            out.add(one);
        }
        return out;
    }

    private static Map<String, Object> describe(EmailSetup.Readiness readiness) {
        Map<String, Object> out = Responses.body();
        out.put("ready", Boolean.valueOf(readiness.ready));
        out.put("problems", readiness.problems);
        out.put("allowedDomains", readiness.allowedDomains);
        return out;
    }

    /** What is wrong with the sent settings, and with each address; nothing is stored. */
    void check(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException {
        ResourceResolver caller = request.getResourceResolver();
        Sent sent = sent(request, AuditSettingsStore.read(caller));
        List<ValidationIssue> issues = issues(sent);
        Map<String, Object> body = Responses.body();
        body.put("valid", Boolean.valueOf(issues.isEmpty()));
        body.put("issues", Responses.issues(issues));
        body.put("recipients", recipients(sent.settings));
        Responses.write(response, 200, body);
    }

    /**
     * Each address with what the settings rules say about it on its own: an error where it cannot be saved, a warning where it
     * can only be kept while email is off.
     */
    private List<Object> recipients(AuditSettings settings) {
        List<Object> out = new ArrayList<Object>();
        Set<String> seen = new HashSet<String>();
        Set<String> domains = email.allowedDomains();
        int count = 0;
        for (String address : settings.emailRecipients) {
            if (++count > AuditSettingsValidator.MAX_RECIPIENTS + 1) {
                break;
            }
            Map<String, Object> one = Responses.body();
            one.put("address", address);
            boolean twice = !seen.add(address.toLowerCase(Locale.ROOT));
            ValidationIssue problem = recipientProblem(twice ? Arrays.asList(address, address)
                    : Collections.singletonList(address), domains);
            boolean blocking = problem != null && (settings.emailEnabled || !"not-allowed".equals(problem.code));
            one.put("state", problem == null ? "ok" : blocking ? "error" : "warning");
            one.put("message", problem == null ? "" : problem.message);
            out.add(one);
        }
        return out;
    }

    private static ValidationIssue recipientProblem(List<String> addresses, Set<String> domains) {
        AuditSettings alone = new AuditSettings();
        // asked as if email were on, so that a domain that is not allowed is named early
        alone.emailEnabled = true;
        alone.emailRecipients = new ArrayList<String>(addresses);
        ValidationIssue found = null;
        for (ValidationIssue issue : AuditSettingsValidator.validate(alone, domains)) {
            // "nothing is allowed here" is said once for the environment, not under each address
            boolean aboutThisOne = RECIPIENTS.equals(issue.field) && !(domains.isEmpty() && "not-allowed".equals(issue.code));
            if (aboutThisOne && (found == null || "duplicate".equals(issue.code))) {
                found = issue;
            }
        }
        return found;
    }

    void save(SlingHttpServletRequest request, SlingHttpServletResponse response) throws IOException, PersistenceException {
        ResourceResolver caller = request.getResourceResolver();
        Sent sent = sent(request, AuditSettingsStore.read(caller));
        List<ValidationIssue> issues = issues(sent);
        if (!issues.isEmpty()) {
            refuse(response, issues);
            return;
        }
        try {
            long version = AuditSettingsStore.save(caller, sent.settings, number(request.getParameter("version"), -1L),
                    email.allowedDomains());
            AuditSettingsStore.Stored stored = AuditSettingsStore.read(caller);
            Map<String, Object> body = Responses.message("Saved. New runs use these settings.");
            body.put("version", Long.valueOf(version));
            body.put("lastModifiedBy", stored.lastModifiedBy);
            body.put("lastModified", Responses.iso(stored.lastModified));
            Responses.write(response, 200, body);
        } catch (InvalidSettingsException e) {
            refuse(response, e.getIssues());
        } catch (VersionedSettings.Conflict e) {
            Responses.message(response, 409, CONFLICT);
        }
    }

    private static void refuse(SlingHttpServletResponse response, List<ValidationIssue> issues) throws IOException {
        Map<String, Object> body = Responses.message(issues.get(0).message);
        body.put("issues", Responses.issues(issues));
        Responses.write(response, 400, body);
    }

    /** The saved settings with what the request changes in them. */
    private static final class Sent {
        AuditSettings settings;
        boolean emailSwitchedOn;
    }

    private List<ValidationIssue> issues(Sent sent) {
        List<ValidationIssue> issues = new ArrayList<ValidationIssue>();
        if (sent.emailSwitchedOn) {
            EmailSetup.Readiness readiness = email.check();
            if (!readiness.ready) {
                issues.add(new ValidationIssue(EMAIL_ENABLED, "not-available",
                        "Email is not set up on this environment, so it cannot be switched on. " + readiness.problems.get(0)));
            }
        }
        issues.addAll(AuditSettingsValidator.validate(sent.settings, email.allowedDomains()));
        return issues;
    }

    private static Sent sent(SlingHttpServletRequest request, AuditSettingsStore.Stored stored) {
        AuditSettings settings = stored.settings;
        boolean emailBefore = settings.emailEnabled;
        // what is not a whole number becomes one that is out of range, so it gets the rule's own words
        settings.keepRuns = whole(request, "keepRuns", settings.keepRuns);
        settings.keepDays = whole(request, "keepDays", settings.keepDays);
        settings.emailEnabled = flag(request, EMAIL_ENABLED, settings.emailEnabled);
        String recipients = request.getParameter(RECIPIENTS);
        if (recipients != null) {
            settings.emailRecipients = new ArrayList<String>();
            for (String address : recipients.split("[\\r\\n,;]+")) {
                if (!address.trim().isEmpty()) {
                    settings.emailRecipients.add(address.trim());
                }
            }
        }
        Sent sent = new Sent();
        sent.settings = settings;
        sent.emailSwitchedOn = settings.emailEnabled && !emailBefore;
        return sent;
    }

    private static boolean flag(SlingHttpServletRequest request, String name, boolean kept) {
        String value = request.getParameter(name);
        return value == null ? kept : "true".equals(value);
    }

    private static int whole(SlingHttpServletRequest request, String name, int kept) {
        String value = request.getParameter(name);
        if (value == null) {
            return kept;
        }
        long number = number(value, -1L);
        return number < Integer.MIN_VALUE || number > Integer.MAX_VALUE ? -1 : (int) number;
    }

    private static long number(String value, long otherwise) {
        try {
            return value == null ? otherwise : Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }
}
