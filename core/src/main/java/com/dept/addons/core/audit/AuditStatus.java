package com.dept.addons.core.audit;

import com.adobe.granite.license.ProductInfoProvider;
import com.dept.addons.core.common.platform.AemPlatform;
import com.dept.addons.core.common.platform.EnvironmentPlaceholders;
import com.dept.addons.core.common.platform.RunModes;
import org.apache.sling.settings.SlingSettingsService;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The on/off switch of Component Audit (scope document, section 7.6). Everything that does work asks it first. The add-on
 * is off unless its configuration says exactly {@code true}, and it is never on outside Author. The shipped configuration
 * takes the value from the environment variable {@value #VARIABLE}; where that is not possible, the configuration
 * {@value #CONFIGURATION} is set directly.
 */
@Component(service = AuditStatus.class, configurationPolicy = ConfigurationPolicy.REQUIRE)
@Designate(ocd = AuditStatus.Config.class)
public class AuditStatus {

    /** The environment variable the shipped configuration reads: a Cloud Manager variable on Cloud Service. */
    public static final String VARIABLE = "DEPT_ADDONS_AUDIT_ENABLED";
    /** The OSGi configuration (PID) of the switch; its property is {@code enabled}. */
    public static final String CONFIGURATION = "com.dept.addons.core.audit.AuditStatus";

    /** The ways an administrator can switch the add-on on, so that the console can show the right steps. */
    public enum SwitchOnSteps {
        /** AEM as a Cloud Service: set the Cloud Manager variable {@value AuditStatus#VARIABLE}. */
        CLOUD_MANAGER_VARIABLE,
        /**
         * AEM 6.5 and AMS: set the environment variable {@value AuditStatus#VARIABLE} for the Java process, or set the OSGi
         * configuration {@value AuditStatus#CONFIGURATION}.
         */
        ENVIRONMENT_VARIABLE_OR_OSGI,
        /** This instance does not read environment variables into configurations: only the OSGi configuration works. */
        OSGI_CONFIGURATION
    }

    private static final Logger LOG = LoggerFactory.getLogger(AuditStatus.class);

    @ObjectClassDefinition(name = "DEPT Addons - Component Audit switch", description = "Turns Component Audit on or off. Author only.")
    public @interface Config {
        @AttributeDefinition(name = "Enabled", description = "Only the text true turns the add-on on. A text, so the environment "
                + "variable " + VARIABLE + " (a Cloud Manager variable on Cloud Service) can fill it.")
        String enabled() default "false";
    }

    @Reference
    private SlingSettingsService slingSettings;

    /** Only words the switch-on steps, so the switch never waits for it. */
    @Reference(cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC,
            policyOption = ReferencePolicyOption.GREEDY)
    private volatile ProductInfoProvider productInfo;

    private volatile boolean switchedOn;
    private volatile boolean variableNotRead;

    /*
     * Deliberately no @Modified: a changed switch re-creates this service, which re-activates the components that use it, so
     * schedules are added or removed when the add-on is turned on or off.
     */
    @Activate
    void activate(Config config) {
        switchedOn = isOn(config.enabled());
        variableNotRead = EnvironmentPlaceholders.isUnresolved(config.enabled());
        LOG.info("Component Audit is switched {}", switchedOn ? "on" : "off");
        if (variableNotRead) {
            LOG.info("This instance does not read environment variables into configurations; to use Component Audit, set "
                    + "enabled to true in the OSGi configuration {}", CONFIGURATION);
        }
    }

    static boolean isOn(String value) {
        return value != null && "true".equalsIgnoreCase(value.trim());
    }

    public boolean isEnabled() {
        return switchedOn && RunModes.isAuthor(slingSettings);
    }

    /** How the add-on is switched on on this instance. */
    public SwitchOnSteps switchOnSteps() {
        if (variableNotRead) {
            return SwitchOnSteps.OSGI_CONFIGURATION;
        }
        return AemPlatform.isCloudService(productInfo) ? SwitchOnSteps.CLOUD_MANAGER_VARIABLE
                : SwitchOnSteps.ENVIRONMENT_VARIABLE_OR_OSGI;
    }
}
