package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.common.validation.ValidationIssue;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The folders to leave out and the folders to read as a sample: where they may be and what they may not be. */
class AuditRequestSkippedFoldersTest {

    private static AuditRequest.Builder complete() {
        return AuditRequest.builder(AuditFocus.COMPLETE, "author1").project("brand-a").contentRoot("/content/brand-a")
                .includeExperienceFragments(true).experienceFragmentRoot("/content/experience-fragments/brand-a");
    }

    private static List<ValidationIssue> check(AuditRequest.Builder b) {
        return b.validate(AuditLimits.DEFAULTS);
    }

    private static boolean has(List<ValidationIssue> issues, String field, String code) {
        for (ValidationIssue issue : issues) {
            if (issue.field.equals(field) && issue.code.equals(code)) {
                return true;
            }
        }
        return false;
    }

    @Test
    void foldersInsideTheChosenOnesAreAccepted() {
        assertTrue(check(complete().leaveOutFolder("/content/brand-a/en/archive").sampleFolder("/content/brand-a/en/locator")).isEmpty());
        assertTrue(check(complete().leaveOutFolder("/content/experience-fragments/brand-a/old")).isEmpty());
    }

    @Test
    void aFolderOutsideTheChosenOnesIsRefused() {
        assertTrue(has(check(complete().leaveOutFolder("/content/brand-b/en")), "leaveOutFolders", "invalid"));
        assertTrue(has(check(complete().sampleFolder("/content/brand-b/en")), "sampleFolders", "invalid"));
        // a folder that only starts with the same letters
        assertTrue(has(check(complete().leaveOutFolder("/content/brand-a2/en")), "leaveOutFolders", "invalid"));
    }

    @Test
    void aChosenFolderItselfCannotBeLeftOut() {
        List<ValidationIssue> issues = check(complete().leaveOutFolder("/content/brand-a"));
        assertTrue(has(issues, "leaveOutFolders", "invalid"));
        assertTrue(issues.get(0).message.startsWith("/content/brand-a is a chosen folder itself"), issues.get(0).message);
    }

    @Test
    void onlySiteFoldersCanBeReadAsASample() {
        assertTrue(has(check(complete().sampleFolder("/content/experience-fragments/brand-a/en")), "sampleFolders", "invalid"));
    }

    @Test
    void theFoldersMustBeUsableContentFolders() {
        for (String bad : new String[] {"/apps/brand-a", "/content/dam/brand-a/x", "/content/brand-a/../x", "/content/brand-a/a b", ""}) {
            assertTrue(has(check(complete().leaveOutFolder(bad)), "leaveOutFolders", "invalid"), bad);
        }
    }

    @Test
    void noFolderIsInsideAnotherOne() {
        assertTrue(has(check(complete().leaveOutFolder("/content/brand-a/en").leaveOutFolder("/content/brand-a/en/old")), "leaveOutFolders",
                "overlap"));
        assertTrue(has(check(complete().leaveOutFolder("/content/brand-a/en").sampleFolder("/content/brand-a/en/locator")), "sampleFolders",
                "overlap"));
        assertTrue(has(check(complete().sampleFolder("/content/brand-a/en").leaveOutFolder("/content/brand-a/en/old")), "leaveOutFolders",
                "overlap"));
        assertTrue(has(check(complete().leaveOutFolder("/content/brand-a/en").sampleFolder("/content/brand-a/en")), "sampleFolders", "overlap"));
    }

    @Test
    void theSameFolderTwiceIsOneFolder() {
        AuditRequest request = complete().leaveOutFolder("/content/brand-a/en/old").leaveOutFolder("/content/brand-a/en/old")
                .build(AuditLimits.DEFAULTS);
        assertEquals(1, request.getLeaveOutFolders().size());
    }

    @Test
    void thereIsAnUpperLimit() {
        AuditRequest.Builder b = complete();
        for (int i = 0; i <= AuditLimits.DEFAULTS.folders; i++) {
            b.leaveOutFolder("/content/brand-a/en/old" + i);
        }
        assertTrue(has(check(b), "leaveOutFolders", "too-many"));
    }

    @Test
    void theyDoNotApplyToARunThatReadsNoContent() {
        AuditRequest.Builder b = AuditRequest.builder(AuditFocus.CODE_HEALTH, "u").project("brand-a").leaveOutFolder("/content/brand-a/old");
        assertTrue(has(check(b), "leaveOutFolders", "not-applicable"));
    }

    @Test
    void theyAreStoredWithTheRunAndCheckedAgainWhenReadBack() {
        AuditRequest request = complete().leaveOutFolder("/content/brand-a/en/archive").sampleFolder("/content/brand-a/en/locator")
                .build(AuditLimits.DEFAULTS);
        AuditRequest back = AuditRequest.fromProperties(request.toProperties(), AuditLimits.DEFAULTS);
        assertEquals(request.getLeaveOutFolders(), back.getLeaveOutFolders());
        assertEquals(request.getSampleFolders(), back.getSampleFolders());
        assertTrue(request.sameQuestion(back));
        assertTrue(!request.sameQuestion(complete().build(AuditLimits.DEFAULTS)), "another folder list is another question");
    }
}
