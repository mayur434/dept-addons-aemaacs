package com.dept.addons.core.audit.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditRunCap;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import javax.jcr.RepositoryException;
import javax.jcr.Session;
import javax.servlet.ServletException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.event.jobs.Job;
import org.apache.sling.event.jobs.JobBuilder;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.testing.mock.sling.servlet.MockSlingHttpServletRequest;
import org.apache.sling.testing.mock.sling.servlet.MockSlingHttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class AuditApiServletTest {

    private final AemContext context = new AemContext();
    private final JobManager jobs = mock(JobManager.class);
    private final Session session = mock(Session.class);

    @BeforeEach
    void repository() throws RepositoryException {
        AuditFixtures.repository(context);
        context.runMode("author");
        context.registerService(JobManager.class, jobs);
        context.registerAdapter(ResourceResolver.class, Session.class, session);
        allowed(true);
        queueAccepts(true);
    }

    private void allowed(boolean yes) throws RepositoryException {
        when(session.hasPermission(anyString(), anyString())).thenReturn(yes);
    }

    private void queueAccepts(boolean yes) {
        when(jobs.addJob(anyString(), org.mockito.ArgumentMatchers.any())).thenReturn(yes ? mock(Job.class) : null);
    }

    private AuditApiServlet servlet(String enabled) {
        context.registerInjectActivateService(new AuditStatus(), Collections.<String, Object>singletonMap("enabled", enabled));
        Map<String, Object> cap = new HashMap<String, Object>();
        cap.put("maxRuns", Integer.valueOf(1));
        cap.put("windowHours", Integer.valueOf(72));
        context.registerInjectActivateService(new AuditRunCap(), cap);
        context.registerInjectActivateService(new AuditRuntime());
        Map<String, Object> hours = new HashMap<String, Object>();
        hours.put("timeZone", "Asia/Kolkata");
        hours.put("fromHour", Integer.valueOf(0));
        hours.put("untilHour", Integer.valueOf(9));
        context.registerInjectActivateService(new com.dept.addons.core.audit.AuditScheduleRules(), hours);
        context.registerInjectActivateService(new com.dept.addons.core.audit.mail.EmailSetup());
        return context.registerInjectActivateService(new AuditApiServlet());
    }

    private MockSlingHttpServletResponse call(AuditApiServlet servlet, String method, String selector, Object... parameters)
            throws ServletException, IOException {
        // the mock resolver has no user, so a signed-in one is put in front of it
        ResourceResolver caller = mock(ResourceResolver.class, delegatesTo(context.resourceResolver()));
        doReturn("lead1").when(caller).getUserID();
        MockSlingHttpServletRequest request = new MockSlingHttpServletRequest(caller, context.bundleContext());
        request.setMethod(method);
        ((org.apache.sling.testing.mock.sling.servlet.MockRequestPathInfo) request.getRequestPathInfo()).setSelectorString(selector);
        Map<String, Object> map = new HashMap<String, Object>();
        for (int i = 0; i < parameters.length; i += 2) {
            map.put((String) parameters[i], parameters[i + 1]);
        }
        request.setParameterMap(map);
        MockSlingHttpServletResponse response = new MockSlingHttpServletResponse();
        servlet.service(request, response);
        return response;
    }

    private MockSlingHttpServletResponse start(AuditApiServlet servlet) throws ServletException, IOException {
        return call(servlet, "POST", "start", "focus", "component-usage", "project", "brand-a", "contentRoot", "/content/brand-a");
    }

    private static JsonObject json(MockSlingHttpServletResponse response) {
        return new JsonParser().parse(response.getOutputAsString()).getAsJsonObject();
    }

    @Test
    void aValidRequestIsStoredQueuedAndAnsweredAtOnce() throws Exception {
        MockSlingHttpServletResponse response = start(servlet("true"));
        assertEquals(202, response.getStatus());
        String id = json(response).get("runId").getAsString();
        assertEquals(RunState.QUEUED, RunStore.find(context.resourceResolver(), id).getState());
        org.mockito.Mockito.verify(jobs).addJob("dept/addons/audit/prepare", Collections.<String, Object>singletonMap("runId", id));
    }

    @Test
    void peopleWithoutTheRightGetNothing() throws Exception {
        AuditApiServlet servlet = servlet("true");
        allowed(false);
        assertEquals(403, start(servlet).getStatus());
        assertEquals(403, call(servlet, "GET", "runs").getStatus());
        assertEquals(403, call(servlet, "POST", "stop", "runId", "x").getStatus());
        assertTrue(RunStore.list(context.resourceResolver()).isEmpty());
    }

    @Test
    void switchedOffNothingStarts() throws Exception {
        AuditApiServlet servlet = servlet("false");
        assertEquals(503, start(servlet).getStatus());
        MockSlingHttpServletResponse status = call(servlet, "GET", "runs");
        assertEquals(200, status.getStatus());
        assertEquals(false, json(status).get("enabled").getAsBoolean());
        org.mockito.Mockito.verifyNoInteractions(jobs);
    }

    @Test
    void problemsAreNamedByFieldAndNothingIsStored() throws Exception {
        AuditApiServlet servlet = servlet("true");
        MockSlingHttpServletResponse response = call(servlet, "POST", "start", "focus", "component-usage", "project",
                new String[] {"a", "b", "c", "d", "e"});
        assertEquals(400, response.getStatus());
        assertTrue(response.getOutputAsString().contains("\"field\":\"projects\""));
        MockSlingHttpServletResponse missing = call(servlet, "POST", "start", "focus", "component-usage", "project", "brand-a",
                "contentRoot", "/content/gone");
        assertEquals(400, missing.getStatus());
        assertEquals(400, call(servlet, "POST", "start").getStatus());
        assertTrue(RunStore.list(context.resourceResolver()).isEmpty());
    }

    @Test
    void aRequestCannotSwitchACheckOff() throws Exception {
        AuditApiServlet servlet = servlet("true");
        start(servlet);
        MockSlingHttpServletResponse second = call(servlet, "POST", "start", "focus", "component-usage", "project", "brand-a",
                "contentRoot", "/content/brand-a", "force", "true", "skipLimit", "true");
        assertEquals(409, second.getStatus());
    }

    @Test
    void aUsedUpLimitSaysWhenToComeBack() throws Exception {
        AuditApiServlet servlet = servlet("true");
        com.dept.addons.core.audit.AuditGate.enter(context.resourceResolver(), "earlier",
                com.dept.addons.core.audit.RunCap.STRICTEST, java.time.Duration.ofHours(3), java.time.Instant.now());
        com.dept.addons.core.audit.AuditGate.release(context.resourceResolver(), "earlier");
        MockSlingHttpServletResponse response = start(servlet);
        assertEquals(429, response.getStatus());
        assertTrue(Long.parseLong(response.getHeader("Retry-After")) > 71 * 3600);
        assertTrue(json(response).has("nextAllowedAt"));
    }

    @Test
    void aRunThatCannotBeQueuedIsClosed() throws Exception {
        AuditApiServlet servlet = servlet("true");
        queueAccepts(false);
        assertEquals(500, start(servlet).getStatus());
        assertEquals(RunState.FAILED, RunStore.list(context.resourceResolver()).get(0).getState());
    }

    @Test
    void aRunCanBeStopped() throws Exception {
        AuditApiServlet servlet = servlet("true");
        String id = json(start(servlet)).get("runId").getAsString();
        assertEquals(202, call(servlet, "POST", "stop", "runId", id).getStatus());
        assertTrue(RunStore.find(context.resourceResolver(), id).getStopRequestedBy() != null);
        assertEquals(404, call(servlet, "POST", "stop", "runId", "unknown").getStatus());
        assertEquals(404, call(servlet, "POST", "stop").getStatus());
    }

    @Test
    void theStatusListsTheRunsAndTheLimit() throws Exception {
        AuditApiServlet servlet = servlet("true");
        start(servlet);
        JsonObject body = json(call(servlet, "GET", "runs"));
        assertEquals("1 run in 3 days", body.get("limit").getAsString());
        assertEquals(1, body.get("runsLeft").getAsInt());
        assertEquals("QUEUED", body.getAsJsonArray("runs").get(0).getAsJsonObject().get("state").getAsString());
    }

    @Test
    void theConsoleIsOfferedTheProjectsTheCallerCanRead() throws Exception {
        context.create().resource("/content/experience-fragments/brand-a");
        JsonObject body = json(call(servlet("true"), "GET", "projects"));
        assertTrue(!body.has("focuses"), body.toString());
        assertEquals(4, body.get("maxProjects").getAsInt());
        JsonObject first = body.getAsJsonArray("projects").get(0).getAsJsonObject();
        assertEquals("brand-a", first.get("name").getAsString());
        assertEquals("/content/brand-a", first.get("contentFolder").getAsString());
        assertEquals("/content/experience-fragments/brand-a", first.get("experienceFragmentFolder").getAsString());
        assertTrue(!body.getAsJsonArray("projects").get(1).getAsJsonObject().has("experienceFragmentFolder"));
    }

    @Test
    void checkingARequestStoresNothingAndSaysWhetherItMayStart() throws Exception {
        AuditApiServlet servlet = servlet("true");
        JsonObject wrong = json(call(servlet, "POST", "validate", "focus", "component-usage"));
        assertEquals(false, wrong.get("valid").getAsBoolean());
        assertEquals(false, wrong.get("canStart").getAsBoolean());
        assertTrue(wrong.getAsJsonArray("issues").size() >= 2);
        JsonObject right = json(call(servlet, "POST", "validate", "focus", "component-usage", "project", "brand-a",
                "contentRoot", "/content/brand-a"));
        assertEquals(true, right.get("canStart").getAsBoolean());
        assertTrue(RunStore.list(context.resourceResolver()).isEmpty());
        org.mockito.Mockito.verifyNoInteractions(jobs);
        start(servlet);
        JsonObject blocked = json(call(servlet, "POST", "validate", "focus", "component-usage", "project", "brand-a",
                "contentRoot", "/content/brand-a"));
        assertEquals(true, blocked.get("valid").getAsBoolean());
        assertEquals(false, blocked.get("canStart").getAsBoolean());
        assertTrue(blocked.get("blockedBy").getAsString()
                .startsWith("A run for the same projects and folders is already queued or running"));
        JsonObject other = json(call(servlet, "POST", "validate", "project", "brand-b", "contentRoot", "/content/brand-b"));
        assertEquals("An audit is already queued or running.", other.get("blockedBy").getAsString());
        assertEquals("busy", other.get("blockCode").getAsString());
        assertEquals("same", blocked.get("blockCode").getAsString());
    }

    @Test
    void aStoredRunIsDescribedInFull() throws Exception {
        AuditApiServlet servlet = servlet("true");
        start(servlet);
        JsonObject run = json(call(servlet, "GET", "runs")).getAsJsonArray("runs").get(0).getAsJsonObject();
        assertTrue(!run.has("focus"), run.toString());
        assertEquals("brand-a", run.getAsJsonArray("projects").get(0).getAsString());
        assertEquals(7, run.getAsJsonArray("steps").size());
        assertEquals("prepare", run.getAsJsonArray("steps").get(0).getAsJsonObject().get("id").getAsString());
    }

    private static final java.time.ZoneId INDIA = java.time.ZoneId.of("Asia/Kolkata");

    /** Tomorrow at the given hour in India, as the console sends it. */
    private MockSlingHttpServletResponse schedule(AuditApiServlet servlet, String selector, int hour) throws Exception {
        String day = java.time.LocalDate.now(INDIA).plusDays(1).toString();
        return call(servlet, "POST", selector, "focus", "component-usage", "project", "brand-a", "contentRoot", "/content/brand-a",
                "when", "schedule", "scheduledDate", day, "scheduledTime", String.format("%02d:00", hour));
    }

    private JobBuilder scheduling() {
        JobBuilder builder = mock(JobBuilder.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        when(jobs.createJob("dept/addons/audit/prepare")).thenReturn(builder);
        return builder;
    }

    @Test
    void aRunCanBeScheduledForTheAllowedHours() throws Exception {
        AuditApiServlet servlet = servlet("true");
        scheduling();
        MockSlingHttpServletResponse response = schedule(servlet, "start", 2);
        assertEquals(202, response.getStatus());
        String id = json(response).get("runId").getAsString();
        assertEquals(RunState.SCHEDULED, RunStore.find(context.resourceResolver(), id).getState());
        assertEquals(java.time.LocalDate.now(INDIA).plusDays(1).atTime(2, 0).atZone(INDIA).toInstant(),
                RunStore.find(context.resourceResolver(), id).getScheduledFor());
        org.mockito.Mockito.verify(jobs, org.mockito.Mockito.never()).addJob(anyString(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void aTimeInWorkingHoursIsRefused() throws Exception {
        AuditApiServlet servlet = servlet("true");
        MockSlingHttpServletResponse response = schedule(servlet, "start", 14);
        assertEquals(400, response.getStatus());
        assertTrue(response.getOutputAsString().contains("\"field\":\"scheduledFor\""));
        assertTrue(response.getOutputAsString().contains("between 00:00 and 09:00 IST"));
        MockSlingHttpServletResponse noDate = call(servlet, "POST", "validate", "focus", "component-usage", "project", "brand-a",
                "contentRoot", "/content/brand-a", "when", "schedule");
        assertTrue(noDate.getOutputAsString().contains("Choose the date to start."));
        assertTrue(noDate.getOutputAsString().contains("\"field\":\"scheduledTime\""));
        JsonObject slot = json(noDate).getAsJsonObject("nextSlot");
        assertTrue(slot.get("time").getAsString().compareTo("09:00") < 0, slot.toString());
        assertTrue(RunStore.list(context.resourceResolver()).isEmpty());
    }

    @Test
    void onlyOneRunIsScheduledAtATimeAndItDoesNotBlockRunningNow() throws Exception {
        AuditApiServlet servlet = servlet("true");
        scheduling();
        schedule(servlet, "start", 2);
        MockSlingHttpServletResponse second = schedule(servlet, "start", 3);
        assertEquals(409, second.getStatus());
        assertTrue(second.getOutputAsString().contains("already scheduled"));
        assertEquals(202, start(servlet).getStatus());
    }

    @Test
    void cancellingAScheduledRunRemovesTheScheduleAndClosesItInTheBackground() throws Exception {
        AuditApiServlet servlet = servlet("true");
        scheduling();
        String id = json(schedule(servlet, "start", 2)).get("runId").getAsString();
        assertEquals(202, call(servlet, "POST", "stop", "runId", id).getStatus());
        org.mockito.Mockito.verify(jobs).getScheduledJobs("dept/addons/audit/prepare", 100, Collections.<String, Object>singletonMap("runId", id));
        org.mockito.Mockito.verify(jobs).addJob("dept/addons/audit/prepare", Collections.<String, Object>singletonMap("runId", id));
    }

    @Test
    void aFinishedRunIsMarkedAndTheCleanUpJobIsAskedToRemoveIt() throws Exception {
        AuditApiServlet servlet = servlet("true");
        String id = json(start(servlet)).get("runId").getAsString();
        assertEquals(409, call(servlet, "POST", "delete", "runId", id).getStatus());
        context.resourceResolver().getResource(RunStore.ROOT + "/" + id)
                .adaptTo(org.apache.sling.api.resource.ModifiableValueMap.class).put("state", "STOPPED");
        context.resourceResolver().commit();
        assertEquals(202, call(servlet, "POST", "delete", "runId", id).getStatus());
        assertEquals("lead1", RunStore.find(context.resourceResolver(), id).getDeleteRequestedBy());
        org.mockito.Mockito.verify(jobs).addJob("dept/addons/audit/housekeeping", Collections.<String, Object>singletonMap("requestedBy", "lead1"));
        assertEquals(404, call(servlet, "POST", "delete", "runId", "unknown").getStatus());
    }

    @Test
    void aPauseBlocksStartingAndSchedulingUntilItIsResumed() throws Exception {
        AuditApiServlet servlet = servlet("true");
        assertEquals(409, call(servlet, "POST", "resume").getStatus());
        for (String run : new String[] {"a", "b"}) {
            com.dept.addons.core.audit.AuditPause.noteFailure(context.resourceResolver(), run, "boom", java.time.Instant.now());
        }
        context.resourceResolver().commit();
        assertEquals(409, start(servlet).getStatus());
        assertEquals(409, schedule(servlet, "start", 2).getStatus());
        JsonObject status = json(call(servlet, "GET", "runs"));
        assertEquals(2, status.getAsJsonObject("pause").getAsJsonArray("failures").size());
        assertEquals("between 00:00 and 09:00 IST", status.getAsJsonObject("schedule").get("allowed").getAsString());
        assertEquals(202, call(servlet, "POST", "resume").getStatus());
        assertEquals(202, start(servlet).getStatus());
    }

    @Test
    void peopleWithoutTheRightCannotDeleteOrResume() throws Exception {
        AuditApiServlet servlet = servlet("true");
        allowed(false);
        assertEquals(403, call(servlet, "POST", "delete", "runId", "x").getStatus());
        assertEquals(403, call(servlet, "POST", "resume").getStatus());
    }
}
