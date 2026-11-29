package com.dept.addons.core.audit;

import com.dept.addons.core.common.platform.RunModes;
import org.apache.sling.settings.SlingSettingsService;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The on/off switch of Component Audit (scope document, section 7.6). Everything that does work asks it first. The add-on
 * is off unless the environment says exactly {@code true}, and it is never on outside Author.
 */
@Component(service = AuditStatus.class, configurationPolicy = ConfigurationPolicy.REQUIRE)
@Designate(ocd = AuditStatus.Config.class)
public class AuditStatus {

    private static final Logger LOG = LoggerFactory.getLogger(AuditStatus.class);

    @ObjectClassDefinition(name = "DEPT Addons - Component Audit switch", description = "Turns Component Audit on or off. Author only.")
    public @interface Config {
        @AttributeDefinition(name = "Enabled", description = "Only the text true turns the add-on on. A text, so the Cloud Manager variable "
                + "DEPT_ADDONS_AUDIT_ENABLED can fill it.")
        String enabled() default "false";
    }

    @Reference
    private SlingSettingsService slingSettings;

    private volatile boolean switchedOn;

    /*
     * Deliberately no @Modified: a changed switch re-creates this service, which re-activates the components that use it, so
     * schedules are added or removed when the add-on is turned on or off.
     */
    @Activate
    void activate(Config config) {
        switchedOn = isOn(config.enabled());
        LOG.info("Component Audit is switched {}", switchedOn ? "on" : "off");
    }

    static boolean isOn(String value) {
        return value != null && "true".equalsIgnoreCase(value.trim());
    }

    public boolean isEnabled() {
        return switchedOn && RunModes.isAuthor(slingSettings);
    }
}
