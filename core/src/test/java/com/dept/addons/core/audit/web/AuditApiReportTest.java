package com.dept.addons.core.audit.web;

import static com.dept.addons.core.audit.web.ApiFixture.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.PageStatusFilter;
import com.dept.addons.core.audit.run.RunStore;
import com.google.gson.JsonObject;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.testing.mock.sling.servlet.MockSlingHttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** One full report per run: what the API makes of a start, whatever else it is asked for. */
@ExtendWith(AemContextExtension.class)
class AuditApiReportTest {

    private static final String[] CHOICES = {"project", "brand-a", "contentRoot", "/content/brand-a"};

    private final AemContext context = new AemContext();
    private ApiFixture api;

    @BeforeEach
    void setUp() {
        context.create().resource("/content/experience-fragments/brand-a/header");
        api = new ApiFixture(context);
        api.start("true");
    }

    private MockSlingHttpServletResponse call(String selector, String... more) {
        Object[] all = new Object[CHOICES.length + more.length];
        System.arraycopy(CHOICES, 0, all, 0, CHOICES.length);
        System.arraycopy(more, 0, all, CHOICES.length, more.length);
        return api.call("POST", selector, all);
    }

    private AuditRequest stored(MockSlingHttpServletResponse started) {
        assertEquals(202, started.getStatus(), started.getOutputAsString());
        return RunStore.find(context.resourceResolver(), json(started).get("runId").getAsString()).getRequest(AuditLimits.DEFAULTS);
    }

    private void finish(String runId) throws PersistenceException {
        ModifiableValueMap record = context.resourceResolver().getResource(RunStore.ROOT + "/" + runId)
                .adaptTo(ModifiableValueMap.class);
        record.put("state", "SUCCEEDED");
        record.put("finishedAt", Long.valueOf(1000L));
        context.resourceResolver().commit();
    }

    @Test
    void everyRunIsTheFullAuditWhateverElseIsSent() {
        AuditRequest audit = stored(call("start", "focus", "code-health", "pageStatus", "live", "component",
                "brand-a/components/content/hero", "componentGroup", "Content", "template", "/conf/x/settings/wcm/templates/page",
                "includeExperienceFragments", "true"));
        assertEquals(AuditFocus.COMPLETE, audit.getFocus());
        assertEquals(PageStatusFilter.ALL, audit.getPageStatus());
        assertTrue(audit.getComponents().isEmpty() && audit.getComponentGroups().isEmpty() && audit.getTemplates().isEmpty());
        assertFalse(audit.isIncludeExperienceFragments());
    }

    @Test
    void experienceFragmentsArePartOfTheReportWheneverAFolderOfThemIsGiven() {
        AuditRequest audit = stored(call("start", "experienceFragmentRoot", "/content/experience-fragments/brand-a"));
        assertTrue(audit.isIncludeExperienceFragments());
        assertEquals("/content/experience-fragments/brand-a", audit.getExperienceFragmentRoots().get(0));
    }

    @Test
    void earlierResultsAreRefusedInPlainWordsAndNeverOffered() {
        MockSlingHttpServletResponse response = call("start", "reuse", "anything");
        assertEquals(400, response.getStatus());
        assertEquals(NewRunApi.NO_REUSE, json(response).get("message").getAsString());
        assertTrue(RunStore.list(context.resourceResolver()).isEmpty());
        JsonObject check = json(call("validate"));
        assertFalse(check.has("candidates") || check.has("canReuse"), check.toString());
    }

    @Test
    void theLatestReportOfTheSameProjectsAndFoldersIsNamed() throws PersistenceException {
        assertFalse(json(call("validate")).has("latestReport"));
        String id = json(call("start")).get("runId").getAsString();
        assertFalse(json(call("validate")).has("latestReport"), "a run that is not finished has no report");
        finish(id);
        JsonObject latest = json(call("validate")).getAsJsonObject("latestReport");
        assertEquals(id, latest.get("runId").getAsString());
        assertTrue(latest.has("finishedAt"), latest.toString());
        assertFalse(json(call("validate", "experienceFragmentRoot", "/content/experience-fragments/brand-a")).has("latestReport"),
                "another folder is another report");
    }

    @Test
    void anIdenticalActiveRunIsRefusedAndNamed() {
        String first = json(call("start")).get("runId").getAsString();
        MockSlingHttpServletResponse again = call("start");
        assertEquals(409, again.getStatus());
        assertEquals(first, json(again).get("activeRunId").getAsString());
        assertEquals(first, json(call("validate")).get("activeSameQuestion").getAsString());
    }
}
