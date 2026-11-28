package com.dept.addons.core.inventory.refresh;

import com.day.cq.replication.Replicator;
import com.day.cq.replication.ReplicationStatusProvider;
import com.dept.addons.core.inventory.console.SettingsStore;
import com.dept.addons.core.inventory.scan.RunBudget;
import com.dept.addons.core.inventory.scan.ScanConfig;
import com.dept.addons.core.inventory.settings.InventorySettings;
import com.dept.addons.core.inventory.settings.SettingsValidator;
import com.dept.addons.core.inventory.settings.ValidationIssue;
import com.dept.addons.core.inventory.snapshot.ProjectStatus;
import com.google.gson.Gson;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;
import org.apache.sling.event.jobs.Job;
import org.apache.sling.event.jobs.consumer.JobExecutionContext;
import org.apache.sling.event.jobs.consumer.JobExecutionResult;
import org.apache.sling.event.jobs.consumer.JobExecutor;
import org.osgi.service.component.ComponentContext;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.component.annotations.ReferenceCardinality;
import org.osgi.service.component.annotations.ReferencePolicy;
import org.osgi.service.component.annotations.ReferencePolicyOption;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The refresh job. Author only: it needs the configuration that exists only under {@code config.author}, so nothing is
 * registered on Publish. It runs on the queue {@code dept-addons} (one job at a time, lowest thread priority).
 *
 * <p>Three actions, chosen by the job property {@code action}:
 * <ul>
 *   <li>{@code refresh} (default): scan, build the snapshot, write it to the DAM, make sure the library page exists, then
 *       publish or unpublish according to the settings;</li>
 *   <li>{@code apply-publish}: only publish or unpublish what is already there (used when the setting changes);</li>
 *   <li>{@code apply-template}: after the console updated the page template, give the library page the areas the new template
 *       has (the top and the footer, once) and, when publishing is on, send the template, its policies and the page to Publish.</li>
 * </ul>
 * A stopped or timed-out run, or a run in which a project failed, never replaces the previous library.
 */
@Component(service = JobExecutor.class, configurationPolicy = ConfigurationPolicy.REQUIRE,
        property = {"job.topics=" + RefreshJob.TOPIC})
public class RefreshJob implements JobExecutor {

    public static final String TOPIC = "dept/addons/componentinventory/refresh";
    public static final String ACTION = "action";
    public static final String APPLY_PUBLISH = "apply-publish";
    public static final String APPLY_TEMPLATE = "apply-template";
    static final String SUBSERVICE = "inventory";
    static final long MAX_NODES = 20_000_000L;
    private static final Logger LOG = LoggerFactory.getLogger(RefreshJob.class);
    private static final Gson GSON = new Gson();
    private static final DateTimeFormatter ID_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS").withZone(ZoneOffset.UTC);

    @Reference
    private ResourceResolverFactory resolverFactory;

    @Reference
    private Replicator replicator;

    /**
     * Optional: used to read the status of many pages in one call. Where a platform does not provide the service, "where used"
     * reads the status page by page instead.
     */
    @Reference(cardinality = ReferenceCardinality.OPTIONAL, policy = ReferencePolicy.DYNAMIC, policyOption = ReferencePolicyOption.GREEDY)
    private volatile ReplicationStatusProvider statusProvider;

    private volatile String version = "unknown";

    /** The bundle's own version, from OSGi: it identifies which build wrote a snapshot. */
    @Activate
    void activate(ComponentContext context) {
        version = context.getBundleContext().getBundle().getVersion().toString();
    }

    @Override
    public JobExecutionResult process(Job job, final JobExecutionContext ctx) {
        Instant start = Instant.now();
        RunRecord rec = new RunRecord();
        rec.id = ID_TIME.format(start) + "-" + UUID.randomUUID().toString().substring(0, 8);
        rec.trigger = str(job, "trigger", "manual");
        rec.requestedBy = str(job, "requestedBy", "");
        rec.startedAt = start.toString();
        try (ResourceResolver resolver = resolverFactory.getServiceResourceResolver(
                Collections.<String, Object>singletonMap(ResourceResolverFactory.SUBSERVICE, SUBSERVICE))) {
            InventorySettings settings = SettingsStore.load(resolver);
            List<ValidationIssue> issues = SettingsValidator.validate(settings, ZoneId.systemDefault(), start);
            if (!issues.isEmpty()) {
                // Not retried: the same settings would fail the same way.
                return finish(resolver, rec, RunRecord.FAILED, "The settings are not valid: " + issues.get(0), ctx, false);
            }
            if (APPLY_PUBLISH.equals(str(job, ACTION, ""))) {
                return applyPublish(resolver, settings, rec, ctx);
            }
            if (APPLY_TEMPLATE.equals(str(job, ACTION, ""))) {
                return applyTemplate(resolver, settings, rec, ctx);
            }
            return refresh(resolver, settings, rec, ctx, start);
        } catch (RunBudget.Aborted stopped) {
            boolean stoppedByUser = stopped.reason() == RunBudget.Reason.CANCELLED;
            return saveAndReturn(rec, stoppedByUser ? RunRecord.CANCELLED : RunRecord.FAILED, stopped.getMessage()
                    + ". The previous library is unchanged.", ctx, false);
        } catch (Exception | LinkageError e) {
            LOG.error("The refresh failed", e);
            return saveAndReturn(rec, RunRecord.FAILED, e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage()), ctx, true);
        }
    }

    private JobExecutionResult refresh(ResourceResolver resolver, InventorySettings settings, RunRecord rec, JobExecutionContext ctx,
            Instant start) throws Exception {
        RunBudget budget = RunBudget.standard(settings.maxRunMinutes * 60_000L, MAX_NODES).stopWhen(ctx::isStopped);
        RefreshResult result = RefreshRun.run(resolver, statusProvider, settings, ScanConfig.from(settings), budget, start, version);
        rec.components = result.components;
        rec.nodesVisited = result.nodesVisited;
        rec.warnings.addAll(result.warnings);
        for (ProjectStatus p : result.projects) {
            RunRecord.Project rp = new RunRecord.Project();
            rp.name = p.project;
            rp.state = p.state.name();
            rp.components = p.components;
            rp.message = p.message;
            rec.projects.add(rp);
        }
        if (result.files == null) {
            return finish(resolver, rec, RunRecord.KEPT_PREVIOUS,
                    "A project could not be read, so the previous library was kept. See the project messages.", ctx, false);
        }
        final PublishService publisher = new PublishService(replicator);
        SnapshotStore.write(resolver, result.files, paths -> {
            try {
                publisher.retire(resolver, paths);
            } catch (Exception e) {
                LOG.warn("Could not take {} usage file(s) off Publish before deleting them", paths.size(), e);
            }
        });
        rec.snapshotWritten = true;
        String message = rec.components + " component(s) from " + rec.projects.size() + " project(s)";
        try {
            publishOrUnpublish(resolver, settings, rec);
        } catch (Exception e) {
            LOG.error("The library was written but publishing failed", e);
            return finish(resolver, rec, RunRecord.FAILED, "The library was written, but publishing failed: " + e.getMessage(), ctx, true);
        }
        return finish(resolver, rec, RunRecord.SUCCEEDED, message + (rec.published ? "; queued for publishing" : ""), ctx, false);
    }

    private JobExecutionResult applyPublish(ResourceResolver resolver, InventorySettings settings, RunRecord rec, JobExecutionContext ctx)
            throws Exception {
        if (settings.publishEnabled && resolver.getResource(SnapshotStore.ROOT + "/" + SnapshotStore.LIBRARY) == null) {
            return finish(resolver, rec, RunRecord.KEPT_PREVIOUS, "Publishing is on, but the library has not been generated yet. Run a refresh first.", ctx, false);
        }
        publishOrUnpublish(resolver, settings, rec);
        return finish(resolver, rec, RunRecord.SUCCEEDED, rec.published ? "Queued for publishing" : "Not published", ctx, false);
    }

    private JobExecutionResult applyTemplate(ResourceResolver resolver, InventorySettings settings, RunRecord rec, JobExecutionContext ctx)
            throws Exception {
        // creates the page when it is missing, and gives an older page the top and the footer the new template has (once)
        String page = LibraryPage.ensure(resolver, settings);
        if (settings.publishEnabled) {
            new PublishService(replicator).publishTemplate(resolver, page);
            rec.published = true;
        }
        return finish(resolver, rec, RunRecord.SUCCEEDED,
                "Page template updated" + (rec.published ? "; template, policies and page queued for publishing" : ""), ctx, false);
    }

    private void publishOrUnpublish(ResourceResolver resolver, InventorySettings settings, RunRecord rec) throws Exception {
        PublishService publisher = new PublishService(replicator);
        // the page exists on Author whether or not it is published: authors and the owner look at it there first
        String page = LibraryPage.ensure(resolver, settings);
        if (settings.publishEnabled) {
            publisher.publish(resolver, page);
            rec.published = true;
        } else {
            publisher.unpublish(resolver, page);
            rec.published = false;
        }
    }

    /** The record travels as the job's result message, so the platform's job history keeps it. */
    private JobExecutionResult finish(ResourceResolver unused, RunRecord rec, String state, String message, JobExecutionContext ctx,
            boolean retry) {
        return result(rec, state, message, ctx, retry);
    }

    /** Used when no resolver is open any more (an exception ended the run). */
    private JobExecutionResult saveAndReturn(RunRecord rec, String state, String message, JobExecutionContext ctx, boolean retry) {
        return result(rec, state, message, ctx, retry);
    }

    private static JobExecutionResult result(RunRecord rec, String state, String message, JobExecutionContext ctx, boolean retry) {
        rec.state = state;
        rec.message = message;
        rec.finishedAt = Instant.now().toString();
        String json = GSON.toJson(rec);
        if (RunRecord.SUCCEEDED.equals(state) || RunRecord.KEPT_PREVIOUS.equals(state)) {
            return ctx.result().message(json).succeeded();
        }
        if (RunRecord.CANCELLED.equals(state) || !retry) {
            return ctx.result().message(json).cancelled();
        }
        return ctx.result().message(json).failed();
    }

    private static String str(Job job, String name, String fallback) {
        Object v = job.getProperty(name);
        return v == null ? fallback : String.valueOf(v);
    }
}
