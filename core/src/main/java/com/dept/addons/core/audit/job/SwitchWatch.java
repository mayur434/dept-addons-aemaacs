package com.dept.addons.core.audit.job;

import com.dept.addons.core.audit.AuditStatus;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;

/**
 * Whether the add-on was switched off while a stage is working, or the add-on itself is being stopped. A changed switch
 * replaces the {@link AuditStatus} service, so the instance a job started with keeps its old answer: each look asks the
 * service registry for the current one. Once off, a watch stays off. A stopping bundle (a deployment, a restarting server) is
 * not a switch-off: the stage is only interrupted and its job is tried again. It serves one job, on one thread.
 */
final class SwitchWatch implements BooleanSupplier {

    /** While the service is being replaced there is none for a moment; missing for longer than this means off. */
    static final long GRACE_MILLIS = 10000L;

    private final Supplier<Boolean> current;
    private final LongSupplier millis;
    private final BooleanSupplier running;
    private boolean off;
    private boolean missing;
    private long missingSince;

    /** @param current whether the switch is on now; null when there is no switch to ask */
    SwitchWatch(Supplier<Boolean> current, LongSupplier millis) {
        this(current, millis, new BooleanSupplier() {
            @Override
            public boolean getAsBoolean() {
                return true;
            }
        });
    }

    /** @param running whether the add-on's bundle is up */
    SwitchWatch(Supplier<Boolean> current, LongSupplier millis, BooleanSupplier running) {
        this.current = current;
        this.millis = millis;
        this.running = running;
    }

    /** True while the add-on's bundle is stopping or gone. */
    BooleanSupplier interrupted() {
        return new BooleanSupplier() {
            @Override
            public boolean getAsBoolean() {
                return !running.getAsBoolean();
            }
        };
    }

    static SwitchWatch of(final BundleContext bundle) {
        return new SwitchWatch(new Supplier<Boolean>() {
            @Override
            public Boolean get() {
                return lookUp(bundle);
            }
        }, new LongSupplier() {
            @Override
            public long getAsLong() {
                return System.nanoTime() / 1000000L;
            }
        }, new BooleanSupplier() {
            @Override
            public boolean getAsBoolean() {
                try {
                    int state = bundle.getBundle().getState();
                    return state == Bundle.ACTIVE || state == Bundle.STARTING;
                } catch (IllegalStateException e) {
                    // the context of a bundle that has stopped
                    return false;
                }
            }
        });
    }

    private static Boolean lookUp(BundleContext bundle) {
        try {
            ServiceReference<AuditStatus> reference = bundle.getServiceReference(AuditStatus.class);
            if (reference == null) {
                return null;
            }
            AuditStatus status = bundle.getService(reference);
            if (status == null) {
                return null;
            }
            try {
                return Boolean.valueOf(status.isEnabled());
            } finally {
                bundle.ungetService(reference);
            }
        } catch (IllegalStateException e) {
            // the bundle is stopping
            return null;
        }
    }

    /** True once the add-on was switched off. */
    @Override
    public boolean getAsBoolean() {
        if (off) {
            return true;
        }
        if (!running.getAsBoolean()) {
            // the switch cannot be asked while the bundle stops, and a stop is no answer
            missing = false;
            return false;
        }
        Boolean on = current.get();
        if (on != null) {
            missing = false;
            off = !on.booleanValue();
        } else if (!missing) {
            missing = true;
            missingSince = millis.getAsLong();
        } else {
            off = millis.getAsLong() - missingSince >= GRACE_MILLIS;
        }
        return off;
    }
}
