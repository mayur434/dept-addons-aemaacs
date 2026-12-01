package com.dept.addons.core.audit.job;

import com.day.cq.wcm.msm.api.LiveRelationshipManager;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditRunCap;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.AuditScheduleRules;
import com.dept.addons.core.audit.AuditServiceAccess;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.content.ContentStages;
import com.dept.addons.core.audit.content.ServerLoad;
import com.dept.addons.core.audit.mail.EmailSetup;
import com.dept.addons.core.audit.mail.SummaryEmailNotifier;
import com.dept.addons.core.audit.notify.WorkflowFailureAlert;
import com.dept.addons.core.audit.query.AuditContentCheck;
import com.dept.addons.core.audit.query.ContentSearch;
import com.dept.addons.core.audit.query.JcrContentSearch;
import com.dept.addons.core.audit.reuse.Reuse;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StagePipeline;
import com.dept.addons.core.audit.run.StageWork;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import javax.jcr.Session;
import org.apache.sling.api.resource.LoginException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;
import org.apache.sling.event.jobs.Job;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.event.jobs.consumer.JobExecutionContext;
import org.apache.sling.event.jobs.consumer.JobExecutionResult;
import org.apache.sling.event.jobs.consumer.JobExecutor;
import org.osgi.framework.BundleContext;
import org.osgi.service.component.annotations.Activate;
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
        "job.topics=dept/addons/audit/derive",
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

    @Reference
    private EmailSetup emailSetup;

    @Reference
    private LiveRelationshipManager liveRelationshipManager;

    private BundleContext bundleContext;

    @Activate
    void activate(BundleContext context) {
        bundleContext = context;
    }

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
            final AtomicReference<StagePipeline> pipelineOfThisJob = new AtomicReference<StagePipeline>();
            StageWork work = new AuditWork(AuditLimits.DEFAULTS, runtime.maxRunTime(), environment(), new AuditWork.Ender() {
                @Override
                public void fail(ResourceResolver same, String id, String why) {
                    pipelineOfThisJob.get().abandon(same, id, why);
                }
            });
            StagePipeline pipeline = new StagePipeline(StageQueues.of(jobManager), new SummaryEmailNotifier(emailSetup), work,
                    new AuditContentCheck(AuditLimits.DEFAULTS), new WorkflowFailureAlert(), derivedCheck(), Clock.systemUTC());
            pipelineOfThisJob.set(pipeline);
            SwitchWatch watch = SwitchWatch.of(bundleContext);
            StagePipeline.Rules rules = new StagePipeline.Rules(status.isEnabled(), runCap.get(), runtime.maxRunTime(),
                    runtime.staleAfter(), scheduleRules.get())
                    // our own reference keeps its old answer if the switch changes while the stage runs
                    .watching(watch).interruptedBy(watch.interrupted());
            StagePipeline.Outcome outcome = pipeline.execute(resolver, runId, stage, rules, new BooleanSupplier() {
                @Override
                public boolean getAsBoolean() {
                    return context.isStopped();
                }
            }, job.getRetryCount() >= job.getNumberOfRetries());
            cleanUpIfEnded(resolver, runId);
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

    /**
     * The end of a run is when there may be something to trim, and when a deletion that waited for it can happen. The clean-up
     * waits its turn on the same queue. Nothing here changes what became of the run: the daily clean-up catches up.
     */
    private void cleanUpIfEnded(ResourceResolver resolver, String runId) {
        try {
            resolver.refresh();
            AuditRun run = RunStore.find(resolver, runId);
            if (run != null && run.getState().isFinished() && jobManager.addJob(AuditHousekeepingJob.TOPIC,
                    Collections.<String, Object>singletonMap("afterRun", runId)) == null) {
                LOG.warn("Audit run {}: the clean-up could not be queued; the daily clean-up catches up", runId);
            }
        } catch (RuntimeException e) {
            LOG.warn("Audit run {}: the clean-up could not be queued; the daily clean-up catches up", runId, e);
        }
    }

    private StagePipeline.DerivedCheck derivedCheck() {
        return new StagePipeline.DerivedCheck() {
            @Override
            public String problem(ResourceResolver resolver, AuditRun run, AuditRequest request, Instant now) {
                return Reuse.coverageProblem(resolver, request, run.getBasedOnRunId(), runtime.reuseFreshness(), now);
            }
        };
    }

    private ContentStages.Environment environment() {
        return new ContentStages.Environment(runtime.pace(), ServerLoad.JVM, new Function<ResourceResolver, ContentSearch>() {
            @Override
            public ContentSearch apply(ResourceResolver resolver) {
                Session session = resolver.adaptTo(Session.class);
                if (session == null) {
                    throw new IllegalStateException("The repository cannot be searched on this instance");
                }
                return new JcrContentSearch(session);
            }
        }, liveRelationshipManager);
    }
}
