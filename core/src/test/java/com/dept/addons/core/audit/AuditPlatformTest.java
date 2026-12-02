package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** The switch and the scheduling hours where a Cloud Manager variable may fill them in, and where it is not read. */
@ExtendWith(AemContextExtension.class)
class AuditPlatformTest {

    private static final String PLACEHOLDER = "$[env:DEPT_ADDONS_AUDIT_ENABLED;default=false]";

    private final AemContext context = new AemContext();

    private AuditStatus status(String enabled) {
        context.runMode("author");
        return context.registerInjectActivateService(new AuditStatus(), Collections.<String, Object>singletonMap("enabled", enabled));
    }

    @Test
    void cloudServiceIsSwitchedOnWithACloudManagerVariable() {
        assertEquals(AuditStatus.SwitchOnSteps.CLOUD_MANAGER_VARIABLE, status("false").switchOnSteps());
    }

    /** A setup that does not fill variables in: the text arrives as written; the add-on stays off and only the OSGi configuration can turn it on. */
    @Test
    void whereTheVariableIsNotReadItStaysOffAndOnlyTheConfigurationWorks() {
        AuditStatus status = status(PLACEHOLDER);
        assertFalse(status.isEnabled());
        assertEquals(AuditStatus.SwitchOnSteps.OSGI_CONFIGURATION, status.switchOnSteps());
    }

    @Test
    void theNamesInTheStepsAreTheOnesTheBuildShips() {
        assertEquals(PLACEHOLDER, "$[env:" + AuditStatus.VARIABLE + ";default=false]");
        assertEquals(AuditStatus.class.getName(), AuditStatus.CONFIGURATION);
    }

    @Test
    void anUnfilledTimeZoneBecomesTheDefaultAndTheHoursStay() {
        Map<String, Object> config = new HashMap<String, Object>();
        config.put("timeZone", "$[env:DEPT_ADDONS_AUDIT_TIMEZONE;default=Asia/Kolkata]");
        config.put("fromHour", Integer.valueOf(0));
        config.put("untilHour", Integer.valueOf(24));
        ScheduleWindow window = context.registerInjectActivateService(new AuditScheduleRules(), config).get();
        assertEquals(ScheduleWindow.DEFAULT_ZONE, window.getZone().getId());
        assertEquals("at any time (IST)", window.describe());
    }
}
