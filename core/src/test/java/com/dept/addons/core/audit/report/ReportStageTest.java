package com.dept.addons.core.audit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.PageStatusFilter;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.summary.BusinessSummary;
import com.dept.addons.core.audit.summary.Metric;
import com.dept.addons.core.audit.summary.SampleResult;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class ReportStageTest {

    private static final String USER = "jane.requester@example.invalid";
    private static final String WORKBOOK = "Component-Audit-northwind_bluefern-2026-11-30.xlsx";

    private final AemContext context = new AemContext();
    private final ReportStage stage = new ReportStage(
            Clock.fixed(Instant.parse("2026-12-01T08:00:00Z"), ZoneOffset.UTC), ExcelLimits.DEFAULTS);
    private int created;

    @BeforeEach
    void repository() {
        AuditFixtures.repository(context);
    }

    private ResourceResolver resolver() {
        return context.resourceResolver();
    }

    private static AuditRequest.Builder complete() {
        return AuditRequest.builder(AuditFocus.COMPLETE, USER).project("northwind").project("bluefern")
                .contentRoot("/content/northwind").contentRoot("/content/bluefern")
                .experienceFragmentRoot("/content/experience-fragments/northwind").includeExperienceFragments(true);
    }

    /** A run with its result stored, as the analyse stage leaves it. */
    private String run(AuditRequest request, AuditResult result) throws Exception {
        String id = RunStore.create(resolver(), request, Instant.parse("2026-11-01T00:00:00Z").plusSeconds(60L * ++created)).getId();
        if (result != null) {
            RunFiles.write(resolver(), id, AuditResult.FILE, result);
        }
        return id;
    }

    private void report(String id, AuditRequest request) throws Exception {
        stage.run(resolver(), id, AuditStage.REPORT, request, () -> false);
    }

    private void succeeded(String id) throws Exception {
        resolver().getResource(RunStore.ROOT + "/" + id).adaptTo(ModifiableValueMap.class).put("state", "SUCCEEDED");
        resolver().commit();
    }

    /** An earlier successful run with content read on the given day. */
    private String earlier(AuditRequest request, String readAt, boolean jsp) throws Exception {
        AuditResult result = SampleResult.complete();
        result.contentReadAt = readAt;
        result.components.components.get(4).hasJsp = jsp;
        String id = run(request, result);
        report(id, request);
        succeeded(id);
        return id;
    }

    private BusinessSummary summary(String id) throws IOException {
        return RunFiles.read(resolver(), id, BusinessSummary.FILE, BusinessSummary.class);
    }

    private Resource file(String id, String name) {
        return resolver().getResource(RunStore.ROOT + "/" + id + "/" + name);
    }

    private Workbook open(String id, String name) throws IOException {
        Resource content = file(id, name).getChild("jcr:content");
        assertEquals(ReportFiles.XLSX_TYPE, content.getValueMap().get("jcr:mimeType", String.class));
        try (InputStream data = content.getValueMap().get("jcr:data", InputStream.class)) {
            return new XSSFWorkbook(data);
        }
    }

    @Test
    void theStageStoresTheSummaryAndOneWorkbook() throws Exception {
        AuditRequest request = complete().build(AuditLimits.DEFAULTS);
        String id = run(request, SampleResult.complete());

        report(id, request);

        BusinessSummary summary = summary(id);
        assertEquals(id, summary.runId);
        assertEquals(Metric.values().length, summary.metrics.size());
        assertEquals("", summary.previousRunId);
        assertEquals(Arrays.asList(WORKBOOK, AuditResult.FILE, BusinessSummary.FILE), files(id));
        try (Workbook workbook = open(id, WORKBOOK)) {
            assertEquals("Overview", workbook.getSheetName(0));
            List<String> all = Workbooks.allText(workbook);
            assertTrue(all.contains(id));
            assertTrue(all.contains("northwind, bluefern  |  Content read on 30 November 2026, 10:15 UTC"), all.toString());
            // nobody's name or address is in a report
            for (String text : all) {
                assertFalse(text.contains("jane.requester"), text);
            }
        }
    }

    private List<String> files(String id) {
        List<String> names = new ArrayList<String>();
        for (Resource child : resolver().getResource(RunStore.ROOT + "/" + id).getChildren()) {
            names.add(child.getName());
        }
        Collections.sort(names);
        return names;
    }

    @Test
    void repeatingTheStageReplacesTheFiles() throws Exception {
        AuditRequest request = complete().build(AuditLimits.DEFAULTS);
        String id = run(request, SampleResult.complete());

        report(id, request);
        report(id, request);

        assertEquals(Arrays.asList(WORKBOOK, AuditResult.FILE, BusinessSummary.FILE), files(id));
    }

    @Test
    void aFallbackFileOfAnEarlierAttemptIsReplaced() throws Exception {
        AuditRequest request = complete().build(AuditLimits.DEFAULTS);
        String id = run(request, SampleResult.complete());
        RunFiles.writeBinary(resolver(), id, WORKBOOK.replace(".xlsx", ".zip"), ReportFiles.ZIP_TYPE,
                new java.io.ByteArrayInputStream(new byte[] {1}));

        report(id, request);

        assertEquals(Arrays.asList(WORKBOOK, AuditResult.FILE, BusinessSummary.FILE), files(id));
    }

    @Test
    void theRemovedReportSettingsChangeNothing() throws Exception {
        AuditRequest request = complete().build(AuditLimits.DEFAULTS);
        String id = run(request, SampleResult.complete());
        RunFiles.write(resolver(), id, "settings.json.gz", Collections.singletonMap("technicalReport", Boolean.FALSE));

        report(id, request);

        assertNotNull(file(id, WORKBOOK));
    }

    @Test
    void theTrendUsesTheComparableRunWithTheNewestEarlierContent() throws Exception {
        AuditRequest request = complete().build(AuditLimits.DEFAULTS);
        earlier(request, "2026-11-01T10:00:00Z", true);
        String second = earlier(request, "2026-11-20T10:00:00Z", false);
        // a run that failed, one of the same content, one with another filter and one of one project do not count
        String failed = earlier(request, "2026-11-25T10:00:00Z", true);
        resolver().getResource(RunStore.ROOT + "/" + failed).adaptTo(ModifiableValueMap.class).put("state", "FAILED");
        earlier(request, SampleResult.READ_AT, true);
        earlier(complete().pageStatus(PageStatusFilter.LIVE).build(AuditLimits.DEFAULTS), "2026-11-26T10:00:00Z", true);
        earlier(AuditRequest.builder(AuditFocus.COMPLETE, USER).project("northwind").contentRoot("/content/northwind")
                .build(AuditLimits.DEFAULTS), "2026-11-27T10:00:00Z", true);
        // created last, but a reuse of the oldest content
        earlier(request, "2026-11-02T10:00:00Z", true);
        String id = run(request, SampleResult.complete());

        report(id, request);

        assertEquals(second, summary(id).previousRunId);
        for (BusinessSummary.Value value : summary(id).metrics) {
            if (value.id.equals(Metric.JSP.getId())) {
                assertEquals("worse", value.trend);
            }
        }
    }

    @Test
    void aDamagedEarlierSummaryIsPassedOver() throws Exception {
        AuditRequest request = complete().build(AuditLimits.DEFAULTS);
        String older = earlier(request, "2026-11-01T10:00:00Z", true);
        String damaged = earlier(request, "2026-11-20T10:00:00Z", true);
        RunFiles.write(resolver(), damaged, BusinessSummary.FILE, "not a summary");
        String id = run(request, SampleResult.complete());

        report(id, request);

        assertEquals(older, summary(id).previousRunId);
    }

    @Test
    void aCodeOnlyRunComparesWithTheLatestEarlierRunThatCoversIt() throws Exception {
        AuditRequest all = complete().build(AuditLimits.DEFAULTS);
        AuditRequest code = AuditRequest.builder(AuditFocus.CODE_HEALTH, USER).project("bluefern").project("northwind")
                .build(AuditLimits.DEFAULTS);
        String covering = earlier(all, "2026-11-01T10:00:00Z", true);
        AuditResult result = SampleResult.complete();
        result.focus = "code-health";
        result.contentReadAt = "";
        result.usageRead = false;
        result.templatesRead = false;
        result.fragmentsRead = false;
        String id = run(code, result);
        // created after it, so not earlier
        earlier(all, "2026-11-10T10:00:00Z", true);

        report(id, code);

        assertEquals(covering, summary(id).previousRunId);
        // no content was read: the file is dated by the day the run was created
        assertNotNull(file(id, "Component-Audit-northwind_bluefern-2026-11-01.xlsx"));
    }

    @Test
    void whatCoversWhat() {
        AuditRequest all = complete().build(AuditLimits.DEFAULTS);
        AuditRequest code = AuditRequest.builder(AuditFocus.CODE_HEALTH, USER).project("bluefern").project("northwind")
                .build(AuditLimits.DEFAULTS);
        AuditRequest usage = AuditRequest.builder(AuditFocus.COMPONENT_USAGE, USER).project("northwind").project("bluefern")
                .contentRoot("/content/bluefern").contentRoot("/content/northwind").build(AuditLimits.DEFAULTS);
        AuditRequest fewerFolders = AuditRequest.builder(AuditFocus.COMPONENT_USAGE, USER).project("northwind")
                .project("bluefern").contentRoot("/content/bluefern").build(AuditLimits.DEFAULTS);
        AuditRequest withoutFragments = AuditRequest.builder(AuditFocus.COMPLETE, USER).project("northwind").project("bluefern")
                .contentRoot("/content/northwind").contentRoot("/content/bluefern").build(AuditLimits.DEFAULTS);

        assertTrue(PreviousSummary.covers(all, code));
        // a complete run counts template and fragment nodes as use, a component usage run does not: no trend between them
        assertFalse(PreviousSummary.covers(all, usage));
        assertTrue(PreviousSummary.covers(usage, usage));
        assertFalse(PreviousSummary.covers(all, withoutFragments));
        assertFalse(PreviousSummary.covers(usage, all));
        // component usage does not compare files, which code health needs
        assertFalse(PreviousSummary.covers(usage, code));
        assertFalse(PreviousSummary.covers(all, fewerFolders));
        assertTrue(PreviousSummary.covers(all, all));
        assertFalse(PreviousSummary.covers(withoutFragments, all));
    }

    @Test
    void aStoppedRunWritesNothingFurther() throws Exception {
        AuditRequest request = complete().build(AuditLimits.DEFAULTS);
        String id = run(request, SampleResult.complete());

        stage.run(resolver(), id, AuditStage.REPORT, request, () -> true);
        assertNull(summary(id));

        int[] asked = {0};
        // asked on entry, after the summary, then between the sheets of the workbook
        stage.run(resolver(), id, AuditStage.REPORT, request, () -> ++asked[0] > 4);
        assertNotNull(summary(id));
        assertNull(file(id, WORKBOOK));
    }

    @Test
    void aRunWithoutAResultFails() throws Exception {
        AuditRequest request = complete().build(AuditLimits.DEFAULTS);
        String id = run(request, null);

        assertThrows(IOException.class, () -> report(id, request));
    }
}
