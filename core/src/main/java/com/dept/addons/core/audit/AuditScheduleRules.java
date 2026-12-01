package com.dept.addons.core.audit;

import com.dept.addons.core.common.platform.EnvironmentPlaceholders;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The hours in which a scheduled audit may start on this environment. The hours live in a configuration per run mode, fixed
 * in version control; the time zone may be set by the environment. Where the instance does not read environment variables
 * into configurations, the default time zone applies until the configuration names another one.
 */
@Component(service = AuditScheduleRules.class, configurationPolicy = ConfigurationPolicy.REQUIRE)
@Designate(ocd = AuditScheduleRules.Config.class)
public class AuditScheduleRules {

    private static final Logger LOG = LoggerFactory.getLogger(AuditScheduleRules.class);

    @ObjectClassDefinition(name = "DEPT Addons - Component Audit scheduling", description = "When scheduled audits may start.")
    public @interface Config {
        @AttributeDefinition(name = "Time zone", description = "A time zone id such as Asia/Kolkata. The environment variable "
                + "DEPT_ADDONS_AUDIT_TIMEZONE (a Cloud Manager variable on Cloud Service) can fill it.")
        String timeZone() default ScheduleWindow.DEFAULT_ZONE;

        @AttributeDefinition(name = "From (hour)", description = "The first hour of the day in which a scheduled audit may start, 0 to 23.")
        int fromHour() default 0;

        @AttributeDefinition(name = "Until (hour)", description = "Scheduled audits start before this hour, 1 to 24. 0 to 24 allows any time.")
        int untilHour() default 9;
    }

    private volatile ScheduleWindow window = ScheduleWindow.STRICTEST;

    @Activate
    @Modified
    void activate(Config config) {
        String zone = config.timeZone();
        if (EnvironmentPlaceholders.isUnresolved(zone)) {
            // not a mistake of anyone: this instance has no way to fill it in
            LOG.info("This instance does not read environment variables into configurations; the audit uses the time zone {}",
                    ScheduleWindow.DEFAULT_ZONE);
            zone = ScheduleWindow.DEFAULT_ZONE;
        }
        window = ScheduleWindow.of(zone, config.fromHour(), config.untilHour());
        if (!ScheduleWindow.isUsable(config.fromHour(), config.untilHour())
                || !window.getZone().getId().equals(String.valueOf(zone).trim())) {
            LOG.error("The audit scheduling settings ({}, {} to {}) are not usable; scheduled audits start {}", zone,
                    Integer.valueOf(config.fromHour()), Integer.valueOf(config.untilHour()), window.describe());
        }
    }

    public ScheduleWindow get() {
        return window;
    }
}
