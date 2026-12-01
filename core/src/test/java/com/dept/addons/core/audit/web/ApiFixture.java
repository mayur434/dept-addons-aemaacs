package com.dept.addons.core.audit.web;

import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditRunCap;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.AuditScheduleRules;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.mail.EmailSetup;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.wcm.testing.mock.aem.junit5.AemContext;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import javax.jcr.RepositoryException;
import javax.jcr.Session;
import javax.servlet.ServletException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.event.jobs.Job;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.testing.mock.sling.servlet.MockRequestPathInfo;
import org.apache.sling.testing.mock.sling.servlet.MockSlingHttpServletRequest;
import org.apache.sling.testing.mock.sling.servlet.MockSlingHttpServletResponse;

/** The audit API on the mock repository, asked by a person with chosen roles. */
final class ApiFixture {

    final AemContext context;
    final JobManager jobs = mock(JobManager.class);
    private final Session session = mock(Session.class);
    private AuditApiServlet servlet;

    ApiFixture(AemContext context) {
        this.context = context;
        AuditFixtures.repository(context);
        context.runMode("author");
        context.registerService(JobManager.class, jobs);
        context.registerAdapter(ResourceResolver.class, Session.class, session);
        queueAccepts(true);
        roles(true, true, true);
    }

    void queueAccepts(boolean yes) {
        when(jobs.addJob(anyString(), any())).thenReturn(yes ? mock(Job.class) : null);
    }

    void roles(boolean admin, boolean technical, boolean business) {
        try {
            when(session.hasPermission(eq(Access.CONTROL), anyString())).thenReturn(admin);
            when(session.hasPermission(eq(Access.TECHNICAL), anyString())).thenReturn(technical);
            when(session.hasPermission(eq(Access.BUSINESS), anyString())).thenReturn(business);
        } catch (RepositoryException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The configuration of the email switch; nothing is set up unless a test puts it here. */
    final Map<String, Object> email = new HashMap<String, Object>();

    AuditApiServlet start(String enabled) {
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
        context.registerInjectActivateService(new AuditScheduleRules(), hours);
        context.registerInjectActivateService(new EmailSetup(), email);
        servlet = context.registerInjectActivateService(new AuditApiServlet());
        return servlet;
    }

    MockSlingHttpServletResponse call(String method, String selector, Object... parameters) {
        // the mock resolver has no user, so a signed-in one is put in front of it
        ResourceResolver caller = mock(ResourceResolver.class, delegatesTo(context.resourceResolver()));
        doReturn("lead1").when(caller).getUserID();
        MockSlingHttpServletRequest request = new MockSlingHttpServletRequest(caller, context.bundleContext());
        request.setMethod(method);
        ((MockRequestPathInfo) request.getRequestPathInfo()).setSelectorString(selector);
        Map<String, Object> map = new HashMap<String, Object>();
        for (int i = 0; i < parameters.length; i += 2) {
            map.put((String) parameters[i], parameters[i + 1]);
        }
        request.setParameterMap(map);
        MockSlingHttpServletResponse response = new MockSlingHttpServletResponse();
        try {
            servlet.service(request, response);
        } catch (ServletException | IOException e) {
            throw new IllegalStateException(e);
        }
        return response;
    }

    static JsonObject json(MockSlingHttpServletResponse response) {
        return new JsonParser().parse(response.getOutputAsString()).getAsJsonObject();
    }
}
