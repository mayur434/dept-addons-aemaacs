package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.adobe.granite.license.ProductInfo;
import com.adobe.granite.license.ProductInfoProvider;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.osgi.framework.Constants;
import org.osgi.framework.Version;

/** What differs between AEM as a Cloud Service, AEM 6.5 LTS and classic AEM 6.5 for the switch and the scheduling hours. */
@ExtendWith(AemContextExtension.class)
class AuditPlatformTest {

    private static final String PLACEHOLDER = "$[env:DEPT_ADDONS_AUDIT_ENABLED;default=false]";

    private final AemContext context = new AemContext();

    private void product(String version) {
        ProductInfo info = mock(ProductInfo.class);
        when(info.getVersion()).thenReturn(Version.parseVersion(version));
        ProductInfoProvider provider = mock(ProductInfoProvider.class);
        when(provider.getProductInfo()).thenReturn(info);
        // above any provider the mocks bring themselves
        context.registerService(ProductInfoProvider.class, provider,
                Collections.<String, Object>singletonMap(Constants.SERVICE_RANKING, Integer.valueOf(Integer.MAX_VALUE)));
    }

    private AuditStatus status(String enabled) {
        context.runMode("author");
        return context.registerInjectActivateService(new AuditStatus(), Collections.<String, Object>singletonMap("enabled", enabled));
    }

    @Test
    void cloudServiceIsSwitchedOnWithACloudManagerVariable() {
        product("2025.5.20936");
        assertEquals(AuditStatus.SwitchOnSteps.CLOUD_MANAGER_VARIABLE, status("false").switchOnSteps());
    }

    @Test
    void sixFiveIsSwitchedOnWithTheEnvironmentOrTheConfiguration() {
        for (String version : new String[] {"6.5.0", "6.6.0"}) {
            product(version);
            assertEquals(AuditStatus.SwitchOnSteps.ENVIRONMENT_VARIABLE_OR_OSGI, status("false").switchOnSteps(), version);
        }
    }

    /** Classic 6.5: the text arrives as written; the add-on stays off and only the OSGi configuration can turn it on. */
    @Test
    void whereTheVariableIsNotReadItStaysOffAndOnlyTheConfigurationWorks() {
        product("6.5.0");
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
