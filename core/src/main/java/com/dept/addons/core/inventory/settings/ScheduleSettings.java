package com.dept.addons.core.inventory.settings;

/** The refresh schedule: off by default; the expression is a Quartz cron expression (Sling scheduled job). */
public final class ScheduleSettings {

    public static final ScheduleSettings OFF = new ScheduleSettings(false, "0 0 2 * * ?");

    public final boolean enabled;
    public final String cron;

    public ScheduleSettings(boolean enabled, String cron) {
        this.enabled = enabled;
        this.cron = cron;
    }
}
