package com.dept.addons.core.contentanalysis;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuditRequestTest {

    private static AuditRequest.Builder valid() {
        return AuditRequest.builder(AnalysisType.OVERALL, "admin")
                .appRoot("/apps/mysite")
                .contentRoot("/content/mysite")
                .confRoot("/conf/mysite");
    }

    @Test
    void appliesDefaults() {
        AuditRequest request = valid().build();
        assertEquals(AuditRequest.DEFAULT_DUPLICATE_THRESHOLD, request.getDuplicateThreshold());
        assertTrue(request.isIncludeFragments());
        assertTrue(request.getComponents().isEmpty());
        assertTrue(request.getTemplates().isEmpty());
    }

    @Test
    void survivesAJobPropertiesRoundTrip() {
        AuditRequest request = valid()
                .component("mysite/components/teaser")
                .template("/conf/mysite/settings/wcm/templates/page-content")
                .includeFragments(false)
                .duplicateThreshold(80)
                .build();
        Map<String, Object> props = request.toJobProperties();
        assertTrue(props.get("contentanalysis.appRoots") instanceof String[], "arrays must be String[] to be storable on a job");
        assertArrayEquals(new String[] {"/apps/mysite"}, (String[]) props.get("contentanalysis.appRoots"));
        assertEquals(request, AuditRequest.fromJobProperties(props));
    }

    @Test
    void readsSingleValuesAndCollectionsFromJobProperties() {
        Map<String, Object> props = new LinkedHashMap<String, Object>();
        props.put("contentanalysis.type", "templates");
        props.put("contentanalysis.requestedBy", "admin");
        props.put("contentanalysis.confRoots", "/conf/a");
        props.put("contentanalysis.contentRoots", Arrays.asList("/content/a", "/content/b"));
        props.put("contentanalysis.duplicateThreshold", "70");
        AuditRequest request = AuditRequest.fromJobProperties(props);
        assertEquals(AnalysisType.TEMPLATES, request.getType());
        assertEquals(Arrays.asList("/conf/a"), request.getConfRoots());
        assertEquals(Arrays.asList("/content/a", "/content/b"), request.getContentRoots());
        assertEquals(70, request.getDuplicateThreshold());
    }

    @Test
    void normalisesAndDeduplicatesPaths() {
        AuditRequest request = valid().appRoot("/apps/mysite/").appRoot("  /apps/mysite ").build();
        assertEquals(Arrays.asList("/apps/mysite"), request.getAppRoots());
    }

    @Test
    void rejectsPathsThatCouldEscapeTheScope() {
        for (String bad : new String[] {"apps/mysite", "/apps/../etc", "/apps/./x", "/apps//x", "/apps/a*", "/apps/a\\b", "/apps/a[1]"}) {
            assertThrows(IllegalArgumentException.class, () -> valid().appRoot(bad).build(), bad);
        }
    }

    @Test
    void requiresAScopeAndAUser() {
        assertThrows(IllegalArgumentException.class, () -> AuditRequest.builder(AnalysisType.OVERALL, "admin").build());
        assertThrows(IllegalArgumentException.class,
                () -> AuditRequest.builder(AnalysisType.OVERALL, " ").appRoot("/apps/x").build());
        assertThrows(IllegalArgumentException.class,
                () -> AuditRequest.builder(null, "admin").appRoot("/apps/x").build());
    }

    @Test
    void validatesTheDuplicateThreshold() {
        assertThrows(IllegalArgumentException.class, () -> valid().duplicateThreshold(-1).build());
        assertThrows(IllegalArgumentException.class, () -> valid().duplicateThreshold(101).build());
        assertEquals(0, valid().duplicateThreshold(0).build().getDuplicateThreshold());
        assertEquals(100, valid().duplicateThreshold(100).build().getDuplicateThreshold());
    }

    @Test
    void reportsEveryProblemAtOnce() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> AuditRequest.builder(AnalysisType.OVERALL, "").appRoot("relative").duplicateThreshold(500).build());
        String message = e.getMessage();
        assertTrue(message.contains("absolute path"), message);
        assertTrue(message.contains("requesting user"), message);
        assertTrue(message.contains("between 0 and 100"), message);
    }

    @Test
    void doesNotTrustAJobNodeJustBecauseItIsInTheRepository() {
        Map<String, Object> props = valid().build().toJobProperties();
        props.put("contentanalysis.contentRoots", new String[] {"/content/../var"});
        assertThrows(IllegalArgumentException.class, () -> AuditRequest.fromJobProperties(props));

        Map<String, Object> noType = valid().build().toJobProperties();
        noType.remove("contentanalysis.type");
        assertThrows(IllegalArgumentException.class, () -> AuditRequest.fromJobProperties(noType));

        Map<String, Object> unknownType = valid().build().toJobProperties();
        unknownType.put("contentanalysis.type", "everything");
        assertThrows(IllegalArgumentException.class, () -> AuditRequest.fromJobProperties(unknownType));

        Map<String, Object> badNumber = valid().build().toJobProperties();
        badNumber.put("contentanalysis.duplicateThreshold", "lots");
        assertThrows(IllegalArgumentException.class, () -> AuditRequest.fromJobProperties(badNumber));
    }

    @Test
    void capsTheNumberOfEntries() {
        AuditRequest.Builder b = valid();
        for (int i = 0; i < AuditRequest.MAX_ENTRIES + 1; i++) {
            b.component("mysite/components/c" + i);
        }
        assertThrows(IllegalArgumentException.class, b::build);
    }

    @Test
    void listsAreImmutable() {
        AuditRequest request = valid().build();
        assertThrows(UnsupportedOperationException.class, () -> request.getAppRoots().add("/apps/other"));
        assertFalse(request.getAppRoots().isEmpty());
    }
}
