package com.dept.addons.core.audit.job;

import com.dept.addons.core.audit.AuditServiceAccess;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.notify.InboxNotifier;
import com.dept.addons.core.audit.notify.WorkflowFailureAlert;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StagePipeline;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.apache.sling.api.resource.LoginException;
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
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** When the timetable of a {@link RepeatingAudit} says so, makes one run of it and queues its first stage. */
@Component(service = JobExecutor.class, configurationPolicy = ConfigurationPolicy.REQUIRE,
        property = {"job.topics=" + RepeatingAudit.TOPIC})
public class RepeatingAuditJob implements JobExecutor {

    /** However the timetable is written, one repeating audit starts at most once in this time. */
    static final Duration SHORTEST_GAP = Duration.ofHours(1);

    private static final Logger LOG = LoggerFactory.getLogger(RepeatingAuditJob.class);

    @Reference
    private ResourceResolverFactory resolverFactory;

    @Reference
    private JobManager jobManager;

    @Reference
    private AuditStatus status;

    @Reference(cardinality = ReferenceCardinality.MULTIPLE, policy = ReferencePolicy.DYNAMIC,
            policyOption = ReferencePolicyOption.GREEDY)
    private volatile List<RepeatingAudit> audits;

    @Override
    public JobExecutionResult process(Job job, JobExecutionContext context) {
        if (!status.isEnabled()) {
            return context.result().message("Component Audit is switched off").succeeded();
        }
        String name = job.getProperty(RepeatingAudit.NAME, String.class);
        List<RepeatingAudit> named = named(name);
        if (named.size() != 1) {
            LOG.warn("No repeating audit was started: {} configurations are called {}", Integer.valueOf(named.size()), name);
            return context.result().message("Not one repeating audit of this name").cancelled();
        }
        RepeatingAudit audit = named.get(0);
        if (audit.getProblem() != null || audit.getRequest() == null) {
            LOG.warn("The repeating audit {} was not started: {}", name, audit.getProblem());
            return context.result().message("Not started: " + audit.getProblem()).cancelled();
        }
        try (ResourceResolver resolver = AuditServiceAccess.open(resolverFactory)) {
            Instant now = Instant.now();
            if (startedLately(resolver, name, now)) {
                LOG.warn("The repeating audit {} started less than {} minutes ago; this start is skipped", name,
                        Long.valueOf(SHORTEST_GAP.toMinutes()));
                return context.result().message("Started lately").succeeded();
            }
            AuditRun run = RunStore.createRepeating(resolver, audit.getRequest(), name, now);
            if (!StageQueues.of(jobManager).add(AuditStage.PREPARE, run.getId())) {
                // nothing will ever pick this run up, so it must not stay waiting
                new StagePipeline(StageQueues.of(jobManager), new InboxNotifier(), null, null, new WorkflowFailureAlert(),
                        Clock.systemUTC()).abandon(resolver, run.getId(), "The audit could not be queued.");
                return context.result().message("Could not be queued").cancelled();
            }
            LOG.info("Audit run {} queued by the repeating audit {}", run.getId(), name);
            return context.result().message("Queued run " + run.getId()).succeeded();
        } catch (LoginException | PersistenceException e) {
            // not retried: the next start of the timetable comes by itself, and a retry could make a second run
            LOG.error("The repeating audit {} could not be started", name, e);
            return context.result().message("Failed: " + e.getMessage()).cancelled();
        }
    }

    private List<RepeatingAudit> named(String name) {
        List<RepeatingAudit> found = new ArrayList<RepeatingAudit>();
        List<RepeatingAudit> all = audits;
        if (all != null && name != null) {
            for (RepeatingAudit audit : all) {
                if (name.equals(audit.getName())) {
                    found.add(audit);
                }
            }
        }
        return found;
    }

    private static boolean startedLately(ResourceResolver resolver, String name, Instant now) {
        for (AuditRun run : RunStore.list(resolver)) {
            if (name.equals(run.getRepeating()) && run.getCreatedAt() != null
                    && run.getCreatedAt().plus(SHORTEST_GAP).isAfter(now)) {
                return true;
            }
        }
        return false;
    }
}
