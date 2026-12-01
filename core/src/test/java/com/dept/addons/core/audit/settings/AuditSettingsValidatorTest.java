package com.dept.addons.core.audit.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.dept.addons.core.common.validation.ValidationIssue;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AuditSettingsValidatorTest {

    private static final Set<String> ALLOWED = EmailAddresses.domains("example.com", "@Dept.Example.org");

    private static List<String> check(AuditSettings settings, Set<String> allowed) {
        List<String> out = new ArrayList<String>();
        for (ValidationIssue issue : AuditSettingsValidator.validate(settings, allowed)) {
            out.add(issue.field + ":" + issue.code);
        }
        return out;
    }

    private static List<String> check(AuditSettings settings) {
        return check(settings, ALLOWED);
    }

    private static AuditSettings email(String... recipients) {
        AuditSettings settings = new AuditSettings();
        settings.emailEnabled = true;
        settings.emailRecipients = new ArrayList<String>(Arrays.asList(recipients));
        return settings;
    }

    private static List<String> of(String... expected) {
        return Arrays.asList(expected);
    }

    @Test
    void theDefaultsAreValidEvenWhereNothingMayBeEmailed() {
        assertEquals(of(), check(new AuditSettings(), Collections.<String>emptySet()));
    }

    @Test
    void retentionHasLimits() {
        AuditSettings settings = new AuditSettings();
        settings.keepRuns = 0;
        settings.keepDays = 6;
        assertEquals(of("keepRuns:range", "keepDays:range"), check(settings));
        settings.keepRuns = 21;
        settings.keepDays = 366;
        assertEquals(of("keepRuns:range", "keepDays:range"), check(settings));
        settings.keepRuns = 20;
        settings.keepDays = 7;
        assertEquals(of(), check(settings));
        settings.keepRuns = 1;
        settings.keepDays = 365;
        assertEquals(of(), check(settings));
    }

    @Test
    void emailNeedsOneToTwentyAddresses() {
        assertEquals(of("emailRecipients:required"), check(email()));
        String[] many = new String[21];
        for (int i = 0; i < many.length; i++) {
            many[i] = "p" + i + "@example.com";
        }
        assertEquals(of("emailRecipients:too-many"), check(email(many)));
        assertEquals(of(), check(email(Arrays.copyOf(many, 20))));
    }

    @Test
    void addressesMustBeValidOnceAndInAnAllowedDomain() {
        assertEquals(of(), check(email("a.b+c@example.com", "Lead@DEPT.example.org")));
        assertEquals(of("emailRecipients:invalid", "emailRecipients:invalid", "emailRecipients:invalid"),
                check(email("someone", "a@b", "x@example.com\r\nBcc: y@example.com")));
        assertEquals(of("emailRecipients:duplicate"), check(email("a@example.com", "A@Example.com")));
        assertEquals(of("emailRecipients:not-allowed", "emailRecipients:not-allowed"),
                check(email("a@other.com", "b@sub.example.com")));
    }

    @Test
    void withoutAnAllowedDomainNothingCanBeEmailed() {
        assertEquals(of("emailRecipients:not-allowed"), check(email("a@example.com"), Collections.<String>emptySet()));
    }

    @Test
    void addressesKeptWhileEmailIsOffNeedNoAllowedDomain() {
        AuditSettings settings = email("a@other.com");
        settings.emailEnabled = false;
        assertEquals(of(), check(settings));
        settings.emailRecipients.add("nonsense");
        assertEquals(of("emailRecipients:invalid"), check(settings));
    }

    @Test
    void whatIsNoSettingAnyMoreIsNotChecked() {
        AuditSettings settings = email("a@example.com");
        settings.technicalReport = false;
        settings.businessReport = false;
        settings.technicalGroup = "";
        settings.businessGroup = null;
        settings.benchmarks = null;
        assertEquals(of(), check(settings));
    }

    @Test
    void missingSettingsAndListsAreReportedNotThrown() {
        AuditSettings settings = new AuditSettings();
        settings.emailRecipients = null;
        assertEquals(of(), check(settings));
        assertEquals(of("settings:required"), check(null));
    }
}
