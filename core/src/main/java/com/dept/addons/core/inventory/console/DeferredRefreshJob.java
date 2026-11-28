package com.dept.addons.core.inventory.console;

import com.dept.addons.core.inventory.refresh.RefreshJob;
import com.dept.addons.core.inventory.refresh.RunRecord;
import com.dept.addons.core.inventory.refresh.RunRecords;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;
import org.apache.sling.event.jobs.Job;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.event.jobs.consumer.JobExecutionContext;
import org.apache.sling.event.jobs.consumer.JobExecutionResult;
import org.apache.sling.event.jobs.consumer.JobExecutor;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Starts a waiting refresh ("Refresh when available") at the time the window opens. It is the executor of a one-off scheduled job
 * that Sling stores, so it fires after a restart too, and it runs on the add-on's own queue, one job at a time with the refresh.
 *
 * <p>At the due time it looks at the request in the record and does one of three things (see {@link DeferredRefresh#decide}): it
 * ignores a request that was cancelled or replaced, it drops one that a refresh started after it already covers, or it starts the
 * refresh. Starting counts as the manual refresh: the time is recorded, so the 3 hours begin again from here, and the refresh is
 * queued with the trigger {@code deferred} and the name of the person who asked. It runs as the service user, which may write the one
 * record of manual refreshes and nothing else in that area.
 */
@Component(service = JobExecutor.class, configurationPolicy = ConfigurationPolicy.REQUIRE,
        property = {"job.topics=" + DeferredRefresh.TOPIC})
public class DeferredRefreshJob implements JobExecutor {

    static final String SUBSERVICE = "inventory";
    private static final Logger LOG = LoggerFactory.getLogger(DeferredRefreshJob.class);

    @Reference
    private ResourceResolverFactory resolverFactory;

    @Reference
    private JobManager jobManager;

    @Override
    public JobExecutionResult process(Job job, JobExecutionContext ctx) {
        String requestId = job.getProperty("requestId") == null ? null : String.valueOf(job.getProperty("requestId"));
        try (ResourceResolver resolver = resolverFactory.getServiceResourceResolver(
                Collections.<String, Object>singletonMap(ResourceResolverFactory.SUBSERVICE, SUBSERVICE))) {
            synchronized (DeferredRefresh.LOCK) {
                return decideAndAct(resolver, requestId, ctx);
            }
        } catch (PersistenceException e) {
            // One line, no stack trace: the cause is almost always access, and a trace says nothing more.
            LOG.error("The waiting refresh could not be started: {}. The service user dept-addons-inventory-service must be able to write "
                    + "/conf/dept-addons/component-inventory/state (set by the repoinit script of this add-on).", e.getMessage());
            return ctx.result().message("Could not start: " + e.getMessage()).cancelled();
        } catch (Exception | LinkageError e) {
            LOG.error("The waiting refresh could not be started", e);
            return ctx.result().message("Could not start: " + e.getClass().getSimpleName()).cancelled();
        }
    }

    private JobExecutionResult decideAndAct(ResourceResolver resolver, String requestId, JobExecutionContext ctx) throws PersistenceException {
        resolver.refresh();
        ManualRefreshState.Pending pending = ManualRefreshState.pending(resolver);
        Newest covering = newestRefresh();
        Instant now = Instant.now();
        switch (DeferredRefresh.decide(pending, requestId, covering.at)) {
            case IGNORE:
                LOG.info("A waiting refresh came due but was cancelled or replaced; nothing to do");
                return ctx.result().message("Cancelled or replaced").succeeded();
            case SKIP_REDUNDANT:
                ManualRefreshState.finish(resolver, new ManualRefreshState.Outcome("skipped", now, covering.at, covering.trigger, null));
                LOG.info("The waiting refresh of {} is not needed: a refresh started at {} already has the changes", pending.by, covering.at);
                return ctx.result().message("Not needed: a refresh started after the request").succeeded();
            default:
                return start(resolver, pending, now, ctx);
        }
    }

    /** The newest refresh of any kind: when it was started (or queued) and how. */
    private static final class Newest {
        Instant at;
        String trigger;
    }

    private JobExecutionResult start(ResourceResolver resolver, ManualRefreshState.Pending pending, Instant now, JobExecutionContext ctx)
            throws PersistenceException {
        ManualRefreshState.Marker previous = ManualRefreshState.read(resolver);
        ManualRefreshState.startWaiting(resolver, now, pending.by);
        Job queued = null;
        try {
            Map<String, Object> props = new HashMap<String, Object>();
            props.put("trigger", "deferred");
            props.put("requestedBy", pending.by);
            queued = jobManager.addJob(RefreshJob.TOPIC, props);
        } finally {
            if (queued == null) {
                ManualRefreshState.restore(resolver, previous); // nothing was queued, so the window is not used up
                ManualRefreshState.finish(resolver, new ManualRefreshState.Outcome("failed", now, null, null, "the refresh could not be queued"));
            }
        }
        if (queued == null) {
            return ctx.result().message("The refresh could not be queued").cancelled();
        }
        LOG.info("The waiting refresh of {} started as the manual refresh of this window", pending.by);
        return ctx.result().message("Started").succeeded();
    }

    /**
     * When the newest refresh of any kind was started (or queued, when it has not started yet): finished runs that wrote a library,
     * the run in progress and runs waiting in the queue. The light jobs for switching publishing and updating the template are not
     * refreshes. {@code at} is null when there is none.
     */
    private Newest newestRefresh() {
        Newest newest = new Newest();
        for (JobManager.QueryType type : new JobManager.QueryType[] {JobManager.QueryType.ACTIVE, JobManager.QueryType.QUEUED}) {
            for (Job j : jobManager.findJobs(type, RefreshJob.TOPIC, 0)) {
                if (j.getProperty(RefreshJob.ACTION) != null) {
                    continue;
                }
                Calendar c = j.getProcessingStarted() != null ? j.getProcessingStarted() : j.getCreated();
                if (c != null && (newest.at == null || c.toInstant().isAfter(newest.at))) {
                    newest.at = c.toInstant();
                    newest.trigger = String.valueOf(j.getProperty("trigger"));
                }
            }
        }
        for (RunRecord r : RunRecords.newest(jobManager.findJobs(JobManager.QueryType.HISTORY, RefreshJob.TOPIC, 50), 50)) {
            if (r.snapshotWritten && RunRecord.SUCCEEDED.equals(r.state) && r.startedAt != null) {
                try {
                    Instant t = Instant.parse(r.startedAt);
                    if (newest.at == null || t.isAfter(newest.at)) {
                        newest.at = t;
                        newest.trigger = r.trigger;
                    }
                    break; // newest first: the first usable one is the newest finished refresh
                } catch (DateTimeParseException ignored) {
                    // a record without a usable time says nothing about when a library was written
                }
            }
        }
        return newest;
    }
}
