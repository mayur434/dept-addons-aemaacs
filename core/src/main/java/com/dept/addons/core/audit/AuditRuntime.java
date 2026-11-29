package com.dept.addons.core.audit;

import java.time.Duration;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;

/** How long a run may take, and so when a run that stopped reporting is considered lost. */
@Component(service = AuditRuntime.class, configurationPolicy = ConfigurationPolicy.REQUIRE)
@Designate(ocd = AuditRuntime.Config.class)
public class AuditRuntime {

    static final int DEFAULT_MINUTES = 120;
    static final int MIN_MINUTES = 10;
    static final int MAX_MINUTES = 720;
    private static final int GRACE_MINUTES = 60;

    @ObjectClassDefinition(name = "DEPT Addons - Component Audit run time", description = "Time limits of audit runs.")
    public @interface Config {
        @AttributeDefinition(name = "Longest run (minutes)", description = "A run that takes longer fails. 10 to 720.")
        int maxRunMinutes() default DEFAULT_MINUTES;
    }

    private volatile int minutes = DEFAULT_MINUTES;

    @Activate
    @Modified
    void activate(Config config) {
        minutes = Math.max(MIN_MINUTES, Math.min(config.maxRunMinutes(), MAX_MINUTES));
    }

    public Duration maxRunTime() {
        return Duration.ofMinutes(minutes);
    }

    /** A lock or a run untouched for this long was left behind by something that died. */
    public Duration staleAfter() {
        return Duration.ofMinutes(minutes + (long) GRACE_MINUTES);
    }
}
