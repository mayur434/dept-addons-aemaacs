package com.dept.addons.core.inventory.refresh;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.apache.sling.event.jobs.Job;

/**
 * The console's view of past runs, taken from the platform's own job history (the queue keeps finished jobs): each run's
 * {@link RunRecord} is the JSON result message of its job. A job that ended without one (stopped by Sling, dropped) still
 * shows, with the state the platform recorded.
 */
public final class RunRecords {

    private static final Gson GSON = new Gson();

    private RunRecords() {
    }

    public static RunRecord of(Job job) {
        RunRecord r = null;
        String message = job.getResultMessage();
        if (message != null && message.startsWith("{")) {
            try {
                r = GSON.fromJson(message, RunRecord.class);
            } catch (JsonParseException ignored) {
                r = null;
            }
        }
        if (r == null) {
            r = new RunRecord();
            r.message = message == null ? "" : message;
            r.state = stateOf(job.getJobState());
        }
        r.id = job.getId();
        if (r.trigger == null) {
            r.trigger = String.valueOf(job.getProperty("trigger"));
        }
        if (r.requestedBy == null) {
            Object by = job.getProperty("requestedBy");
            r.requestedBy = by == null ? "" : String.valueOf(by);
        }
        if (r.startedAt == null) {
            r.startedAt = iso(job.getProcessingStarted() != null ? job.getProcessingStarted() : job.getCreated());
        }
        if (r.finishedAt == null) {
            r.finishedAt = iso(job.getFinishedDate());
        }
        return r;
    }

    /** The most recent finished runs, newest first. */
    public static List<RunRecord> newest(Collection<Job> finished, int limit) {
        List<Job> sorted = new ArrayList<Job>(finished);
        Collections.sort(sorted, new Comparator<Job>() {
            @Override
            public int compare(Job a, Job b) {
                return Long.compare(time(b), time(a));
            }
        });
        List<RunRecord> out = new ArrayList<RunRecord>();
        for (Job j : sorted.subList(0, Math.min(limit, sorted.size()))) {
            out.add(of(j));
        }
        return out;
    }

    private static long time(Job j) {
        Calendar c = j.getFinishedDate() != null ? j.getFinishedDate() : j.getCreated();
        return c == null ? 0L : c.getTimeInMillis();
    }

    private static String iso(Calendar c) {
        return c == null ? null : c.toInstant().toString();
    }

    private static String stateOf(Job.JobState s) {
        if (s == null) {
            return RunRecord.FAILED;
        }
        switch (s) {
            case SUCCEEDED:
                return RunRecord.SUCCEEDED;
            case STOPPED:
                return RunRecord.CANCELLED;
            case QUEUED:
            case ACTIVE:
                return RunRecord.ACTIVE;
            default:
                return RunRecord.FAILED;
        }
    }
}
