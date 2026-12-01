package com.dept.addons.core.audit.web;

import static com.dept.addons.core.audit.web.ApiFixture.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ReadVolume;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.summary.BusinessSummary;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.testing.mock.sling.servlet.MockSlingHttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Who gets what from the API: business readers never a path, a resource type or the Technical Audit. */
@ExtendWith(AemContextExtension.class)
class AuditApiRolesTest {

    private final AemContext context = new AemContext();
    private ApiFixture api;
    private String id;

    @BeforeEach
    void aFinishedRun() throws IOException {
        api = new ApiFixture(context);
        api.start("true");
        id = json(api.call("POST", "start", "focus", "component-usage", "project", "brand-a", "contentRoot", "/content/brand-a",
                "component", "brand-a/components/content/hero")).get("runId").getAsString();
        BusinessSummary summary = new BusinessSummary();
        summary.runId = id;
        summary.overallScore = Integer.valueOf(75);
        BusinessSummary.Value value = new BusinessSummary.Value();
        value.id = "components.total";
        value.label = "Components";
        value.status = BusinessSummary.AMBER;
        summary.metrics.add(value);
        RunFiles.write(context.resourceResolver(), id, BusinessSummary.FILE, summary);
        AuditResult result = new AuditResult();
        result.contentRoots.add("/content/brand-a");
        RunFiles.write(context.resourceResolver(), id, AuditResult.FILE, result);
        for (String name : new String[] {"Component-Audit-brand-a-2026-11-30.xlsx", "Business-Summary-brand-a-2026-11-30.zip"}) {
            RunFiles.writeBinary(context.resourceResolver(), id, name, "application/zip", new ByteArrayInputStream(new byte[] {1}));
        }
        ReadVolume volume = new ReadVolume();
        volume.indexHits = 42;
        volume.pages = 7;
        RunStore.recordVolume(context.resourceResolver(), id, volume);
        ModifiableValueMap record = context.resourceResolver().getResource(RunStore.ROOT + "/" + id)
                .adaptTo(ModifiableValueMap.class);
        record.put("state", "SUCCEEDED");
        record.put("message", "/content/brand-a/en holds brand-a/components/content/hero");
        record.put("stageLog", new String[] {"prepare@1000", "components@2000", "later-step@3000"});
        context.resourceResolver().commit();
    }

    private static String files(JsonObject run) {
        StringBuilder names = new StringBuilder();
        JsonArray files = run.getAsJsonArray("files");
        for (int i = 0; i < files.size(); i++) {
            names.append(files.get(i).getAsJsonObject().get("name").getAsString()).append(';');
        }
        return names.toString();
    }

    @Test
    void aBusinessReaderGetsNumbersAndNoFile() {
        api.roles(false, false, true);
        MockSlingHttpServletResponse detail = api.call("GET", "run", "runId", id);
        MockSlingHttpServletResponse list = api.call("GET", "runs");
        for (MockSlingHttpServletResponse response : new MockSlingHttpServletResponse[] {detail, list}) {
            assertEquals(200, response.getStatus());
            String body = response.getOutputAsString();
            for (String secret : new String[] {"/content", "/apps", "components/", ".xlsx", ".zip", "contentRoots", "templates\":["}) {
                assertFalse(body.contains(secret), secret + " in " + body);
            }
            assertFalse(body.contains("runsLeft") || body.contains("\"pause\""), body);
        }
        JsonObject run = json(detail);
        assertEquals("", files(run));
        assertEquals(75, run.getAsJsonObject("summary").get("overallScore").getAsInt());
        assertEquals(42, run.getAsJsonObject("volume").get("indexHits").getAsInt());
    }

    @Test
    void showingARunNeverOpensItsStoredResult() throws IOException {
        // not a compressed result at all: whoever opened it could not tell the volume
        RunFiles.writeBinary(context.resourceResolver(), id, AuditResult.FILE, "application/gzip",
                new ByteArrayInputStream(new byte[] {1}));
        api.roles(false, true, false);
        assertEquals(7, json(api.call("GET", "run", "runId", id)).getAsJsonObject("volume").get("pages").getAsInt());
        context.resourceResolver().delete(context.resourceResolver()
                .getResource(RunStore.ROOT + "/" + id + "/" + AuditResult.FILE));
        context.resourceResolver().commit();
        assertEquals(42, json(api.call("GET", "run", "runId", id)).getAsJsonObject("volume").get("indexHits").getAsInt());
    }

    @Test
    void aTechnicalReaderSeesPathsAndTheWorkbook() {
        api.roles(false, true, false);
        JsonObject run = json(api.call("GET", "run", "runId", id));
        assertEquals("Component-Audit-brand-a-2026-11-30.xlsx;", files(run));
        assertEquals("/content/brand-a", run.getAsJsonArray("contentRoots").get(0).getAsString());
        assertTrue(run.get("message").getAsString().startsWith("/content"));
    }

    @Test
    void anAdministratorSeesTheWorkbookAndEveryStepWhateverItsName() {
        JsonObject run = json(api.call("GET", "run", "runId", id));
        assertEquals("Component-Audit-brand-a-2026-11-30.xlsx;", files(run));
        assertTrue(run.get("steps").toString().contains("later-step"), run.toString());
        assertTrue(json(api.call("GET", "runs")).has("runsLeft"));
        assertEquals(404, api.call("GET", "run", "runId", "../gate").getStatus());
    }

    @Test
    void aRunFromBeforeTheOneWorkbookStillOffersItsFullReport() throws Exception {
        context.resourceResolver().delete(context.resourceResolver()
                .getResource(RunStore.ROOT + "/" + id + "/Component-Audit-brand-a-2026-11-30.xlsx"));
        RunFiles.writeBinary(context.resourceResolver(), id, "Technical-Audit-brand-a-2026-11-30.xlsx", "application/zip",
                new ByteArrayInputStream(new byte[] {1}));
        context.resourceResolver().commit();
        assertEquals("Technical-Audit-brand-a-2026-11-30.xlsx;", files(json(api.call("GET", "run", "runId", id))));
    }

    @Test
    void readersCannotAskForOrDoWhatBelongsToAdministrators() {
        api.roles(false, true, true);
        for (String view : new String[] {"projects", "settings"}) {
            assertEquals(403, api.call("GET", view, "project", "brand-a").getStatus(), view);
        }
        for (String action : new String[] {"validate", "start", "stop", "delete", "resume", "check", "save"}) {
            MockSlingHttpServletResponse response = api.call("POST", action, "runId", id);
            assertEquals(403, response.getStatus(), action);
            assertEquals(AuditApiServlet.ADMINS_ONLY, json(response).get("message").getAsString());
        }
        JsonObject who = json(api.call("GET", "context")).getAsJsonObject("roles");
        assertFalse(who.get("admin").getAsBoolean());
        assertTrue(who.get("technical").getAsBoolean() && who.get("business").getAsBoolean());
    }

    @Test
    void peopleOutsideTheGroupsGetNothing() {
        api.roles(false, false, false);
        for (String view : new String[] {"context", "runs", "run", "projects", "settings"}) {
            assertEquals(403, api.call("GET", view, "runId", id).getStatus(), view);
        }
        assertEquals(403, api.call("POST", "start").getStatus());
        assertEquals(404, api.call("GET", "start").getStatus());
    }

    @Test
    void aServerFaultIsOneFriendlyLineWithAReference() {
        context.resourceResolver().adaptTo(javax.jcr.Session.class);
        ApiFixture.json(api.call("GET", "context"));
        org.mockito.Mockito.when(api.jobs.addJob(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any()))
                .thenThrow(new IllegalStateException("secret detail"));
        MockSlingHttpServletResponse response = api.call("POST", "delete", "runId", id);
        assertEquals(500, response.getStatus());
        assertTrue(json(response).get("message").getAsString().startsWith(Responses.SERVER_FAULT));
        assertFalse(response.getOutputAsString().contains("secret"));
    }
}
