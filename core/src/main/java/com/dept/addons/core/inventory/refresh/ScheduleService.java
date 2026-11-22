package com.dept.addons.core.inventory.refresh;

import com.dept.addons.core.inventory.settings.InventorySettings;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.event.jobs.ScheduledJobInfo;

/**
 * Keeps one Sling scheduled job in line with the settings. Scheduled jobs are stored by Sling and survive restarts, so this
 * only runs when the settings are saved: remove what is scheduled, schedule again when the schedule is on.
 */
public final class ScheduleService {

    private ScheduleService() {
    }

    /** Returns the errors Sling reports for the expression; empty when scheduled (or switched off). */
    public static List<String> apply(JobManager jobs, InventorySettings settings) {
        for (ScheduledJobInfo info : jobs.getScheduledJobs(RefreshJob.TOPIC, 100)) {
            info.unschedule();
        }
        List<String> errors = new ArrayList<String>();
        if (settings.schedule.enabled) {
            Map<String, Object> props = new HashMap<String, Object>();
            props.put("trigger", "schedule");
            jobs.createJob(RefreshJob.TOPIC).properties(props).schedule().cron(settings.schedule.cron).add(errors);
        }
        return errors;
    }

    public static boolean isScheduled(JobManager jobs) {
        Collection<ScheduledJobInfo> scheduled = jobs.getScheduledJobs(RefreshJob.TOPIC, 1);
        return !scheduled.isEmpty();
    }
}
