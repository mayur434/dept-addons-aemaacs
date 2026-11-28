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
 * The run limit of this environment (scope document, section 6.7). The values live in a configuration per run mode, fixed
 * in version control: changing them takes a review and a deployment.
 */
@Component(service = AuditRunCap.class, configurationPolicy = ConfigurationPolicy.REQUIRE)
@Designate(ocd = AuditRunCap.Config.class)
public class AuditRunCap {

    private static final Logger LOG = LoggerFactory.getLogger(AuditRunCap.class);

    @ObjectClassDefinition(name = "DEPT Addons - Component Audit run limit", description = "How often an audit may run on this environment.")
    public @interface Config {
        @AttributeDefinition(name = "Runs", description = "Runs allowed in the window, 1 to 24.")
        int maxRuns() default 1;

        @AttributeDefinition(name = "Window (hours)", description = "Length of the rolling window, 1 to 720 hours.")
        int windowHours() default 72;
    }

    private volatile RunCap cap = RunCap.STRICTEST;

    @Activate
    @Modified
    void activate(Config config) {
        cap = RunCap.of(config.maxRuns(), config.windowHours());
        if (!RunCap.isUsable(config.maxRuns(), config.windowHours())) {
            LOG.error("The audit run limit ({} runs in {} hours) is not usable; {} run in {} hours is used", Integer.valueOf(config.maxRuns()),
                    Integer.valueOf(config.windowHours()), Integer.valueOf(cap.maxRuns), Integer.valueOf(cap.windowHours));
        }
    }

    public RunCap get() {
        return cap;
    }
}
