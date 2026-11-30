package com.dept.addons.core.audit.job;

import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditRunCap;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.AuditScheduleRules;
import com.dept.addons.core.audit.AuditServiceAccess;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.notify.InboxNotifier;
import com.dept.addons.core.audit.notify.WorkflowFailureAlert;
import com.dept.addons.core.audit.query.AuditContentCheck;
import com.dept.addons.core.audit.run.StagePipeline;
import com.dept.addons.core.audit.run.StageWork;
import java.time.Clock;
import java.util.function.BooleanSupplier;
import org.apache.sling.api.resource.LoginException;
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

/** Runs one stage of one run. The rules of moving between stages are in {@link StagePipeline}. */
@Component(service = JobExecutor.class, configurationPolicy = ConfigurationPolicy.REQUIRE, property = {
        // one entry per AuditStage; AuditBuildGuardsTest keeps the two lists equal
        "job.topics=dept/addons/audit/prepare",
        "job.topics=dept/addons/audit/components",
        "job.topics=dept/addons/audit/usage",
        "job.topics=dept/addons/audit/templates",
        "job.topics=dept/addons/audit/fragments",
        "job.topics=dept/addons/audit/analyse",
        "job.topics=dept/addons/audit/report",
        "job.topics=dept/addons/audit/finalise"
})
public class AuditStageJob implements JobExecutor {

    private static final Logger LOG = LoggerFactory.getLogger(AuditStageJob.class);

    @Reference
    private ResourceResolverFactory resolverFactory;

    @Reference
    private JobManager jobManager;

    @Reference
    private AuditStatus status;

    @Reference
    private AuditRunCap runCap;

    @Reference
    private AuditRuntime runtime;

    @Reference
    private AuditScheduleRules scheduleRules;

    /** No stage reads or analyses anything yet: a run passes through its stages and finishes. */
    private final StageWork work = new StageWork() {
        @Override
        public void run(ResourceResolver resolver, String runId, AuditStage stage, AuditRequest request, BooleanSupplier stop) {
            LOG.info("Audit run {}: stage {} has no work yet", runId, stage.getId());
        }
    };

    @Override
    public JobExecutionResult process(Job job, final JobExecutionContext context) {
        String topic = job.getTopic();
        AuditStage stage = AuditStage.fromId(topic.substring(topic.lastIndexOf('/') + 1));
        String runId = job.getProperty(StageQueues.RUN_ID, String.class);
        if (stage == null || runId == null) {
            LOG.warn("An audit job without a stage or a run was dropped (topic {})", topic);
            return context.result().message("Not an audit stage").cancelled();
        }
        try (ResourceResolver resolver = AuditServiceAccess.open(resolverFactory)) {
            StagePipeline pipeline = new StagePipeline(StageQueues.of(jobManager), new InboxNotifier(), work,
                    new AuditContentCheck(AuditLimits.DEFAULTS), new WorkflowFailureAlert(), Clock.systemUTC());
            StagePipeline.Rules rules = new StagePipeline.Rules(status.isEnabled(), runCap.get(), runtime.maxRunTime(),
                    runtime.staleAfter(), scheduleRules.get());
            StagePipeline.Outcome outcome = pipeline.execute(resolver, runId, stage, rules, new BooleanSupplier() {
                @Override
                public boolean getAsBoolean() {
                    return context.isStopped();
                }
            }, job.getRetryCount() >= job.getNumberOfRetries());
            switch (outcome) {
                case RETRY:
                    return context.result().message("Will be tried again").failed();
                case DROP:
                    return context.result().message("Given up").cancelled();
                default:
                    return context.result().succeeded();
            }
        } catch (LoginException e) {
            LOG.error("The audit service user cannot log in; check the repoinit and service user mapping of the audit", e);
            return context.result().message("The audit service user cannot log in").failed();
        }
    }
}
