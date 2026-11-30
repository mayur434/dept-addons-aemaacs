package com.dept.addons.core.audit;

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
 * in version control; the time zone may be set by the environment.
 */
@Component(service = AuditScheduleRules.class, configurationPolicy = ConfigurationPolicy.REQUIRE)
@Designate(ocd = AuditScheduleRules.Config.class)
public class AuditScheduleRules {

    private static final Logger LOG = LoggerFactory.getLogger(AuditScheduleRules.class);

    @ObjectClassDefinition(name = "DEPT Addons - Component Audit scheduling", description = "When scheduled audits may start.")
    public @interface Config {
        @AttributeDefinition(name = "Time zone", description = "A time zone id such as Asia/Kolkata. The Cloud Manager variable "
                + "DEPT_ADDONS_AUDIT_TIMEZONE can fill it.")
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
        window = ScheduleWindow.of(config.timeZone(), config.fromHour(), config.untilHour());
        if (!ScheduleWindow.isUsable(config.fromHour(), config.untilHour())
                || !window.getZone().getId().equals(String.valueOf(config.timeZone()).trim())) {
            LOG.error("The audit scheduling settings ({}, {} to {}) are not usable; scheduled audits start {}", config.timeZone(),
                    Integer.valueOf(config.fromHour()), Integer.valueOf(config.untilHour()), window.describe());
        }
    }

    public ScheduleWindow get() {
        return window;
    }
}
