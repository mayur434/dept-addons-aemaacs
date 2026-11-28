package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuditRequestTest {

    private static AuditRequest.Builder usage() {
        return AuditRequest.builder(AuditFocus.COMPONENT_USAGE, "author1").project("brand-a").contentRoot("/content/brand-a");
    }

    private static boolean has(List<ValidationIssue> issues, String field, String code) {
        for (ValidationIssue issue : issues) {
            if (issue.field.equals(field) && issue.code.equals(code)) {
                return true;
            }
        }
        return false;
    }

    private static List<ValidationIssue> check(AuditRequest.Builder b) {
        return b.validate(AuditLimits.DEFAULTS);
    }

    @Test
    void aSimpleRequestIsValid() {
        assertTrue(check(usage()).isEmpty());
    }

    @Test
    void oneToFourProjects() {
        assertTrue(has(check(AuditRequest.builder(AuditFocus.CODE_HEALTH, "u")), "projects", "required"));
        AuditRequest.Builder four = usage().project("b").project("c").project("d");
        assertTrue(check(four).isEmpty());
        assertTrue(has(check(four.project("e")), "projects", "too-many"));
    }

    @Test
    void theSameProjectTwiceCountsOnce() {
        assertEquals(1, usage().project("brand-a").build(AuditLimits.DEFAULTS).getProjects().size());
    }

    @Test
    void projectsThatReachOutsideTheirFolderAreRefused() {
        for (String bad : new String[] {"..", ".", "a/b", "/apps", "*", "", "dept-addons", "wcm", "acs-commons"}) {
            assertTrue(has(check(AuditRequest.builder(AuditFocus.CODE_HEALTH, "u").project(bad)), "projects", "invalid"), bad);
        }
    }

    @Test
    void foldersMustBeOrdinaryContentFolders() {
        for (String bad : new String[] {"/apps/brand-a", "/content", "/content/dam/brand-a", "/content/../var", "/content/dept-addons",
                "/content/experience-fragments/brand-a", "/content/a b"}) {
            AuditRequest.Builder b = AuditRequest.builder(AuditFocus.COMPONENT_USAGE, "u").project("brand-a").contentRoot(bad);
            assertTrue(has(check(b), "contentRoots", "invalid"), bad);
        }
        assertTrue(has(check(usage().contentRoot("/content/brand-a/en")), "contentRoots", "overlap"));
    }

    @Test
    void atMostTwentyFolders() {
        AuditRequest.Builder b = usage();
        for (int i = 1; i < 20; i++) {
            b.contentRoot("/content/site" + i);
        }
        assertTrue(check(b).isEmpty());
        assertTrue(has(check(b.contentRoot("/content/site20")), "contentRoots", "too-many"));
    }

    @Test
    void codeHealthReadsNoContentSoTakesNoFolderOrStatus() {
        AuditRequest.Builder b = AuditRequest.builder(AuditFocus.CODE_HEALTH, "u").project("brand-a");
        assertTrue(check(b).isEmpty());
        assertTrue(has(check(b.contentRoot("/content/brand-a").pageStatus(PageStatusFilter.LIVE)), "contentRoots", "not-applicable"));
        assertTrue(has(check(b), "pageStatus", "not-applicable"));
    }

    @Test
    void experienceFragmentFoldersAreAskedForOnlyWhenFragmentsAreRead() {
        AuditRequest.Builder complete = AuditRequest.builder(AuditFocus.COMPLETE, "u").project("brand-a").contentRoot("/content/brand-a");
        assertTrue(check(complete).isEmpty());
        assertTrue(has(check(complete.includeExperienceFragments(true)), "experienceFragmentRoots", "required"));
        assertTrue(check(complete.experienceFragmentRoot("/content/experience-fragments/brand-a")).isEmpty());
        assertTrue(has(check(usage().experienceFragmentRoot("/content/experience-fragments/brand-a")),
                "experienceFragmentRoots", "not-applicable"));
    }

    @Test
    void componentFiltersStayInsideTheSelectedProjects() {
        assertTrue(check(usage().component("brand-a/components/content/hero")).isEmpty());
        for (String bad : new String[] {"brand-b/components/hero", "brand-a/components", "brand-a/../components/x",
                "/apps/brand-a/components/hero", "core/wcm/components/text/v2/text"}) {
            assertTrue(has(check(usage().component(bad)), "components", "invalid"), bad);
        }
    }

    @Test
    void filtersAreRefusedWhereTheyDoNotApply() {
        AuditRequest.Builder templates = AuditRequest.builder(AuditFocus.TEMPLATE_USAGE, "u").project("brand-a")
                .contentRoot("/content/brand-a");
        assertTrue(check(templates.template("/conf/brand-a/settings/wcm/templates/page")
                .template("/apps/brand-a/templates/old")).isEmpty());
        assertTrue(has(check(templates.component("brand-a/components/hero")), "components", "not-applicable"));
        assertTrue(has(check(usage().template("/conf/brand-a/settings/wcm/templates/page")), "templates", "not-applicable"));
    }

    @Test
    void templatesOfOtherProjectsOrOtherPlacesAreRefused() {
        for (String bad : new String[] {"/apps/brand-b/templates/old", "/libs/wcm/foundation/templates/x", "/conf/brand-a/settings",
                "/apps/brand-a/templates/../../x"}) {
            AuditRequest.Builder b = AuditRequest.builder(AuditFocus.TEMPLATE_USAGE, "u").project("brand-a")
                    .contentRoot("/content/brand-a").template(bad);
            assertTrue(has(check(b), "templates", "invalid"), bad);
        }
    }

    @Test
    void aRequestSurvivesTheJobAndIsCheckedAgain() {
        AuditRequest request = usage().component("brand-a/components/hero").componentGroup("Brand A - Content")
                .pageStatus(PageStatusFilter.NOT_LIVE).build(AuditLimits.DEFAULTS);
        Map<String, Object> props = request.toJobProperties();
        AuditRequest back = AuditRequest.fromJobProperties(props, AuditLimits.DEFAULTS);
        assertEquals(request.getFocus(), back.getFocus());
        assertEquals(request.getProjects(), back.getProjects());
        assertEquals(request.getContentRoots(), back.getContentRoots());
        assertEquals(request.getComponents(), back.getComponents());
        assertEquals(request.getComponentGroups(), back.getComponentGroups());
        assertEquals(PageStatusFilter.NOT_LIVE, back.getPageStatus());
        assertEquals(request.plan(), back.plan());

        props.put(AuditRequest.KEY_PROJECTS, new String[] {"a", "b", "c", "d", "e"});
        InvalidAuditRequestException refused = assertThrows(InvalidAuditRequestException.class,
                () -> AuditRequest.fromJobProperties(props, AuditLimits.DEFAULTS));
        assertTrue(has(refused.getIssues(), "projects", "too-many"));
    }

    @Test
    void limitsCanBeLoweredButNeverRaised() {
        AuditLimits raised = AuditLimits.of(9999, 99, 99000000L);
        assertEquals(2000, raised.components);
        assertEquals(20, raised.folders);
        assertEquals(2000000L, raised.indexHits);
        AuditLimits unset = AuditLimits.of(0, -1, 0);
        assertEquals(1000000L, unset.indexHits);
        assertTrue(has(usage().contentRoot("/content/other").validate(AuditLimits.of(10, 1, 10)), "contentRoots", "too-many"));
    }
}
