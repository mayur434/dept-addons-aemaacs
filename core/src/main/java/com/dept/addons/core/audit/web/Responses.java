package com.dept.addons.core.audit.web;

import com.dept.addons.core.common.util.Json;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.sling.api.SlingHttpServletRequest;
import org.apache.sling.api.SlingHttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The one shape of every answer of the audit API: JSON that is never cached, with plain words for people. */
final class Responses {

    static final String SERVER_FAULT = "Something went wrong on the server; nothing was changed. Reference: ";

    private static final Logger LOG = LoggerFactory.getLogger(Responses.class);

    private Responses() {
    }

    static void write(SlingHttpServletResponse response, int status, Map<String, Object> body) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.getWriter().write(Json.write(body));
    }

    static void message(SlingHttpServletResponse response, int status, String text) throws IOException {
        write(response, status, message(text));
    }

    static Map<String, Object> message(String text) {
        Map<String, Object> body = body();
        body.put("message", text);
        return body;
    }

    static Map<String, Object> body() {
        return new LinkedHashMap<String, Object>();
    }

    /** One friendly line with a reference; the details go to the log under it. */
    static void unexpected(SlingHttpServletResponse response, Throwable e) throws IOException {
        String reference = UUID.randomUUID().toString().substring(0, 8);
        LOG.error("An audit request failed (reference {})", reference, e);
        message(response, 500, SERVER_FAULT + reference);
    }

    static List<Object> issues(List<ValidationIssue> issues) {
        List<Object> out = new ArrayList<Object>();
        for (ValidationIssue issue : issues) {
            Map<String, Object> one = body();
            one.put("field", issue.field);
            one.put("code", issue.code);
            one.put("message", issue.message);
            out.add(one);
        }
        return out;
    }

    static String iso(Instant instant) {
        return instant == null ? null : instant.toString();
    }

    static String[] values(SlingHttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        return values == null ? new String[0] : values;
    }
}
