package com.dept.addons.core.audit.job;

import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.AuditServiceAccess;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.notify.InboxNotifier;
import com.dept.addons.core.audit.notify.WorkflowFailureAlert;
import com.dept.addons.core.audit.run.Housekeeping;
import com.dept.addons.core.audit.run.StagePipeline;
import com.dept.addons.core.audit.run.StageWork;
import com.dept.addons.core.audit.run.StorageUsage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.apache.sling.api.resource.LoginException;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;
import org.apache.sling.event.jobs.Job;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.event.jobs.ScheduledJobInfo;
import org.apache.sling.event.jobs.consumer.JobExecutionContext;
import org.apache.sling.event.jobs.consumer.JobExecutionResult;
import org.apache.sling.event.jobs.consumer.JobExecutor;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The clean-up of the audit's data, daily, whenever a run ends and whenever someone deletes one, on the same ordered queue as the runs, so
 * the two never overlap. Its schedule
 * exists only while the audit is switched on. The component is immediate: a delayed one is activated only when a job asks for
 * it, and no job would ever come to create the schedule.
 */
@Component(service = JobExecutor.class, configurationPolicy = ConfigurationPolicy.REQUIRE, immediate = true,
        property = {"job.topics=" + AuditHousekeepingJob.TOPIC})
@Designate(ocd = AuditHousekeepingJob.Config.class)
public class AuditHousekeepingJob implements JobExecutor {

    public static final String TOPIC = "dept/addons/audit/housekeeping";

    private static final Logger LOG = LoggerFactory.getLogger(AuditHousekeepingJob.class);

    @ObjectClassDefinition(name = "DEPT Addons - Component Audit clean-up", description = "What the audit keeps, and when it removes the rest.")
    public @interface Config {
        @AttributeDefinition(name = "When", description = "Cron expression of the daily clean-up.")
        String cron() default "0 30 3 * * ?";

        @AttributeDefinition(name = "Runs kept", description = "Finished runs kept, last ended first, while the console settings say "
                + "nothing. Counted apart, this many each: successful runs that read content, successful runs made from kept "
                + "results, and runs that did not succeed. 1 to 20.")
        int keepRuns() default 10;

        @AttributeDefinition(name = "Days kept", description = "A finished run is removed after this many days, while the console "
                + "settings say nothing. 7 to 365.")
        int keepDays() default 90;

        @AttributeDefinition(name = "Storage warning (MB)", description = "The console warns when the audit stores more than this. "
                + "1 to 100000.")
        int storageWarningMb() default DEFAULT_STORAGE_WARNING_MB;
    }

    static final int DEFAULT_STORAGE_WARNING_MB = 200;

    @Reference
    private ResourceResolverFactory resolverFactory;

    @Reference
    private JobManager jobManager;

    @Reference
    private AuditStatus status;

    @Reference
    private AuditRuntime runtime;

    private volatile int keepRuns = 10;
    private volatile int keepDays = 90;
    private volatile long storageWarningBytes;

    @Activate
    void activate(Config config) {
        keepRuns = Math.max(1, Math.min(config.keepRuns(), 20));
        keepDays = Math.max(7, Math.min(config.keepDays(), 365));
        storageWarningBytes = Math.max(1, Math.min(config.storageWarningMb(), 100000)) * 1024L * 1024L;
        // remove first, so a repeated activation never leaves two schedules
        for (ScheduledJobInfo scheduled : jobManager.getScheduledJobs(TOPIC, 100)) {
            scheduled.unschedule();
        }
        if (status.isEnabled()) {
            List<String> errors = new ArrayList<String>();
            jobManager.createJob(TOPIC).schedule().cron(config.cron()).add(errors);
            if (!errors.isEmpty()) {
                LOG.error("The audit clean-up could not be scheduled: {}", errors);
            }
        }
    }

    @Override
    public JobExecutionResult process(Job job, JobExecutionContext context) {
        if (!status.isEnabled()) {
            return context.result().message("Component Audit is switched off").succeeded();
        }
        try (ResourceResolver resolver = AuditServiceAccess.open(resolverFactory)) {
            // the clean-up only closes runs; it never starts a stage
            StagePipeline pipeline = new StagePipeline(StageQueues.of(jobManager), new InboxNotifier(), new StageWork() {
                @Override
                public void run(ResourceResolver r, String runId, AuditStage stage, AuditRequest request, BooleanSupplier stop) {
                    throw new IllegalStateException("The clean-up runs no stage");
                }
            }, null, new WorkflowFailureAlert(), Clock.systemUTC());
            Housekeeping.Report report = Housekeeping.run(resolver, pipeline, keepRuns, Duration.ofDays(keepDays), runtime.staleAfter(),
                    Instant.now());
            LOG.info("Audit clean-up: {}", report);
            StorageUsage storage = StorageUsage.measure(resolver, storageWarningBytes, Instant.now());
            if (storage.overLimit) {
                LOG.warn("Component Audit stores {} bytes, more than the warning limit of {}", Long.valueOf(storage.bytes),
                        Long.valueOf(storage.limitBytes));
            }
            return context.result().message(report.toString()).succeeded();
        } catch (LoginException | PersistenceException e) {
            LOG.error("The audit clean-up failed; it runs again tomorrow", e);
            return context.result().message("Failed: " + e.getMessage()).cancelled();
        }
    }
}
