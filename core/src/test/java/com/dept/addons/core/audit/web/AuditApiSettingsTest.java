package com.dept.addons.core.audit.web;

import static com.dept.addons.core.audit.web.ApiFixture.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.settings.AuditSettings;
import com.dept.addons.core.audit.settings.AuditSettingsStore;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import org.apache.sling.testing.mock.sling.servlet.MockSlingHttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class AuditApiSettingsTest {

    private final AemContext context = new AemContext();
    private ApiFixture api;

    @BeforeEach
    void setUp() {
        context.create().resource(AuditSettingsStore.ROOT);
        api = new ApiFixture(context);
        api.email.put("email.allowedDomains", new String[] {"example.com"});
        api.start("true");
    }

    private AuditSettings saved() {
        return AuditSettingsStore.read(context.resourceResolver()).settings;
    }

    @Test
    void theTabGetsTheSettingsAndAFewFactsOfTheEnvironment() {
        JsonObject body = json(api.call("GET", "settings"));
        assertEquals(0, body.get("version").getAsInt());
        assertEquals(10, body.getAsJsonObject("settings").get("keepRuns").getAsInt());
        assertEquals(4, body.getAsJsonObject("settings").entrySet().size());
        assertFalse(body.has("metrics"));
        assertFalse(body.getAsJsonObject("email").get("ready").getAsBoolean());
        assertTrue(body.getAsJsonObject("email").getAsJsonArray("problems").size() > 0);
        assertEquals("example.com", body.getAsJsonObject("email").getAsJsonArray("allowedDomains").get(0).getAsString());
        JsonObject environment = body.getAsJsonObject("environment");
        assertEquals(1, environment.get("runsLeft").getAsInt());
        assertTrue(environment.has("scheduleHours") && environment.has("limit"));
        assertFalse(environment.has("reuseDays"));
    }

    @Test
    void savingAsksForTheVersion() {
        MockSlingHttpServletResponse response = api.call("POST", "save", "version", "0", "keepRuns", "5");
        assertEquals(200, response.getStatus(), response.getOutputAsString());
        assertEquals(1, json(response).get("version").getAsInt());
        assertEquals(5, saved().keepRuns);
        assertEquals(90, saved().keepDays);
        MockSlingHttpServletResponse stale = api.call("POST", "save", "version", "0", "keepRuns", "6");
        assertEquals(409, stale.getStatus());
        assertEquals(SettingsApi.CONFLICT, json(stale).get("message").getAsString());
        assertEquals(409, api.call("POST", "save", "keepRuns", "6").getStatus());
    }

    @Test
    void theCheckAndTheSaveGiveTheSameWords() {
        Object[] wrong = {"version", "0", "keepRuns", "ten", "keepDays", "6.5"};
        JsonObject check = json(api.call("POST", "check", wrong));
        MockSlingHttpServletResponse save = api.call("POST", "save", wrong);
        assertEquals(400, save.getStatus());
        assertEquals(check.get("issues"), json(save).get("issues"));
        String all = check.toString();
        for (String expected : new String[] {"Keep between 1 and 20 runs.", "Keep reports between 7 and 365 days."}) {
            assertTrue(all.contains(expected), expected + " in " + all);
        }
        assertEquals(0, AuditSettingsStore.read(context.resourceResolver()).version);
    }

    @Test
    void theCheckSaysWhatIsWrongWithEachAddress() {
        JsonArray each = json(api.call("POST", "check", "emailRecipients",
                "anna@example.com\nnot-an-address\nbo@elsewhere.org\nANNA@example.com")).getAsJsonArray("recipients");
        String[] states = {"ok", "error", "warning", "error"};
        String[] words = {"", "is not an email address", "is not allowed on this environment", "is entered twice"};
        for (int i = 0; i < states.length; i++) {
            JsonObject one = each.get(i).getAsJsonObject();
            assertEquals(states[i], one.get("state").getAsString(), one.toString());
            assertTrue(one.get("message").getAsString().contains(words[i]), one.toString());
        }
    }

    @Test
    void emailCannotBeSwitchedOnWhereItIsNotSetUp() {
        MockSlingHttpServletResponse response = api.call("POST", "save", "version", "0", "emailEnabled", "true", "emailRecipients",
                "anna@example.com");
        assertEquals(400, response.getStatus());
        assertTrue(response.getOutputAsString().contains("Email is not set up on this environment"));
        assertFalse(saved().emailEnabled);
        // switched off, addresses may be kept for later
        assertEquals(200, api.call("POST", "save", "version", "0", "emailRecipients", "anna@example.com\nbo@example.com").getStatus());
        assertEquals(2, saved().emailRecipients.size());
        assertEquals(200, api.call("POST", "save", "version", "1", "emailRecipients", "").getStatus());
        assertTrue(saved().emailRecipients.isEmpty());
    }
}
