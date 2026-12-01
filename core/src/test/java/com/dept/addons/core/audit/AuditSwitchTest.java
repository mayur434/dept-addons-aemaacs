package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class AuditSwitchTest {

    private final AemContext context = new AemContext();

    private AuditStatus status(String enabled) {
        return context.registerInjectActivateService(new AuditStatus(), Collections.<String, Object>singletonMap("enabled", enabled));
    }

    @Test
    void onlyTheWordTrueTurnsItOn() {
        assertTrue(AuditStatus.isOn("true"));
        assertTrue(AuditStatus.isOn(" TRUE "));
        for (String off : new String[] {null, "", "false", "yes", "1", "$[env:DEPT_ADDONS_AUDIT_ENABLED;default=false]"}) {
            assertFalse(AuditStatus.isOn(off), String.valueOf(off));
        }
    }

    @Test
    void onOnAuthorWhenSwitchedOn() {
        context.runMode("author");
        assertTrue(status("true").isEnabled());
    }

    @Test
    void offByDefault() {
        context.runMode("author");
        assertFalse(context.registerInjectActivateService(new AuditStatus()).isEnabled());
    }

    @Test
    void neverOnPublish() {
        context.runMode("publish");
        assertFalse(status("true").isEnabled());
    }

    @Test
    void theRunLimitIsReadFromTheConfigurationAndFallsBackWhenUnusable() {
        Map<String, Object> stage = new HashMap<String, Object>();
        stage.put("maxRuns", Integer.valueOf(5));
        stage.put("windowHours", Integer.valueOf(24));
        assertEquals(5, context.registerInjectActivateService(new AuditRunCap(), stage).get().maxRuns);
        stage.put("maxRuns", Integer.valueOf(1000));
        RunCap fallback = context.registerInjectActivateService(new AuditRunCap(), stage).get();
        assertEquals(1, fallback.maxRuns);
        assertEquals(72, fallback.windowHours);
    }
}
