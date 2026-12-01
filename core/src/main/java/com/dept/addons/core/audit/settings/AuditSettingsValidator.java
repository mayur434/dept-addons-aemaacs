package com.dept.addons.core.audit.settings;

import com.dept.addons.core.common.validation.ValidationIssue;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The rules of the audit settings, one problem per field. The console and every save use these, so a request that bypasses
 * the console gets the same message.
 *
 * <p>Field names: {@code settings}, {@code keepRuns}, {@code keepDays} and {@code emailRecipients}.
 */
public final class AuditSettingsValidator {

    public static final int MIN_KEEP_RUNS = 1;
    public static final int MAX_KEEP_RUNS = 20;
    public static final int MIN_KEEP_DAYS = 7;
    public static final int MAX_KEEP_DAYS = 365;
    public static final int MAX_RECIPIENTS = 20;
    private AuditSettingsValidator() {
    }

    /** @param allowedEmailDomains the domains this environment may send to, in lower case; empty means none */
    public static List<ValidationIssue> validate(AuditSettings settings, Collection<String> allowedEmailDomains) {
        List<ValidationIssue> issues = new ArrayList<ValidationIssue>();
        if (settings == null) {
            issue(issues, "settings", "required", "No settings were sent.");
            return issues;
        }
        if (settings.keepRuns < MIN_KEEP_RUNS || settings.keepRuns > MAX_KEEP_RUNS) {
            issue(issues, "keepRuns", "range", "Keep between " + MIN_KEEP_RUNS + " and " + MAX_KEEP_RUNS + " runs.");
        }
        if (settings.keepDays < MIN_KEEP_DAYS || settings.keepDays > MAX_KEEP_DAYS) {
            issue(issues, "keepDays", "range", "Keep reports between " + MIN_KEEP_DAYS + " and " + MAX_KEEP_DAYS + " days.");
        }
        email(issues, settings, allowedEmailDomains);
        return issues;
    }

    private static void email(List<ValidationIssue> issues, AuditSettings settings, Collection<String> allowedDomains) {
        List<String> recipients = settings.emailRecipients == null ? new ArrayList<String>() : settings.emailRecipients;
        if (recipients.size() > MAX_RECIPIENTS) {
            issue(issues, "emailRecipients", "too-many", "Enter at most " + MAX_RECIPIENTS + " email addresses.");
            return;
        }
        if (settings.emailEnabled && recipients.isEmpty()) {
            issue(issues, "emailRecipients", "required", "Enter at least one email address, or switch email off.");
            return;
        }
        boolean nothingAllowed = settings.emailEnabled && (allowedDomains == null || allowedDomains.isEmpty());
        if (nothingAllowed) {
            issue(issues, "emailRecipients", "not-allowed",
                    "No email domain is allowed on this environment, so nothing can be emailed. Switch email off, "
                            + "or ask your AEM administrator.");
        }
        Set<String> seen = new HashSet<String>();
        for (String recipient : recipients) {
            String address = recipient == null ? "" : recipient.trim();
            if (!EmailAddresses.isValid(address)) {
                issue(issues, "emailRecipients", "invalid", "'" + address + "' is not an email address.");
            } else if (!seen.add(address.toLowerCase(Locale.ROOT))) {
                issue(issues, "emailRecipients", "duplicate", "'" + address + "' is entered twice.");
            } else if (settings.emailEnabled && !nothingAllowed && !EmailAddresses.isAllowed(address, allowedDomains)) {
                issue(issues, "emailRecipients", "not-allowed",
                        "Email to '" + EmailAddresses.domainOf(address) + "' is not allowed on this environment.");
            }
        }
    }

    private static void issue(List<ValidationIssue> issues, String field, String code, String message) {
        issues.add(new ValidationIssue(field, code, message));
    }
}
