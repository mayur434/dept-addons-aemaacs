package com.dept.addons.core.inventory.refresh;

import com.day.cq.replication.Replicator;
import com.dept.addons.core.inventory.console.SettingsStore;
import com.dept.addons.core.inventory.scan.RunBudget;
import com.dept.addons.core.inventory.scan.ScanConfig;
import com.dept.addons.core.inventory.scan.SlingRepo;
import com.dept.addons.core.inventory.settings.InventorySettings;
import com.dept.addons.core.inventory.settings.SettingsValidator;
import com.dept.addons.core.inventory.settings.ValidationIssue;
import com.dept.addons.core.inventory.snapshot.ProjectStatus;
import com.dept.addons.core.platform.BuildInfo;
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
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.ConfigurationPolicy;
import org.osgi.service.component.annotations.Reference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The refresh job. Author only: it needs the configuration that exists only under {@code config.author}, so nothing is
 * registered on Publish. It runs on the queue {@code dept-addons} (one job at a time, lowest thread priority).
 *
 * <p>Two actions, chosen by the job property {@code action}:
 * <ul>
 *   <li>{@code refresh} (default): scan, build the snapshot, write it to the DAM, make sure the library page exists, then
 *       publish or unpublish according to the settings;</li>
 *   <li>{@code apply-publish}: only publish or unpublish what is already there (used when the setting changes).</li>
 * </ul>
 * A stopped or timed-out run, or a run in which a project failed, never replaces the previous snapshot.
 */
@Component(service = JobExecutor.class, configurationPolicy = ConfigurationPolicy.REQUIRE,
        property = {"job.topics=" + RefreshJob.TOPIC})
public class RefreshJob implements JobExecutor {

    public static final String TOPIC = "dept/addons/componentinventory/refresh";
    public static final String ACTION = "action";
    public static final String APPLY_PUBLISH = "apply-publish";
    static final String SUBSERVICE = "inventory";
    static final long MAX_NODES = 20_000_000L;
    private static final Logger LOG = LoggerFactory.getLogger(RefreshJob.class);
    private static final DateTimeFormatter ID_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS").withZone(ZoneOffset.UTC);

    @Reference
    private ResourceResolverFactory resolverFactory;

    @Reference
    private Replicator replicator;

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
            return refresh(resolver, settings, rec, ctx, start);
        } catch (RunBudget.Aborted stopped) {
            boolean stoppedByUser = stopped.reason() == RunBudget.Reason.CANCELLED;
            return saveAndReturn(rec, stoppedByUser ? RunRecord.CANCELLED : RunRecord.FAILED, stopped.getMessage()
                    + ". The previous snapshot is unchanged.", ctx, false);
        } catch (Exception | LinkageError e) {
            LOG.error("The refresh failed", e);
            return saveAndReturn(rec, RunRecord.FAILED, e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage()), ctx, true);
        }
    }

    private JobExecutionResult refresh(ResourceResolver resolver, InventorySettings settings, RunRecord rec, JobExecutionContext ctx,
            Instant start) throws Exception {
        RunBudget budget = RunBudget.standard(settings.maxRunMinutes * 60_000L, MAX_NODES).stopWhen(ctx::isStopped);
        RefreshResult result = RefreshRun.run(new SlingRepo(resolver), settings, ScanConfig.defaults(settings.excludedGroups), budget,
                start, BuildInfo.version(), BuildInfo.flavour());
        rec.components = result.components;
        rec.pagesSeen = result.pagesSeen;
        rec.pagesCounted = result.pagesCounted;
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
                    "A project could not be read, so the previous snapshot was kept. See the project messages.", ctx, false);
        }
        final PublishService publisher = new PublishService(replicator);
        SnapshotStore.write(resolver, result.files, path -> {
            try {
                publisher.retire(resolver, path);
            } catch (Exception e) {
                LOG.warn("Could not take {} off Publish before deleting it", path, e);
            }
        });
        rec.snapshotWritten = true;
        String message = rec.components + " component(s) from " + rec.projects.size() + " project(s); " + rec.pagesCounted
                + " page(s) counted";
        try {
            publishOrUnpublish(resolver, settings, rec);
        } catch (Exception e) {
            LOG.error("The snapshot was written but publishing failed", e);
            return finish(resolver, rec, RunRecord.FAILED, "The snapshot was written, but publishing failed: " + e.getMessage(), ctx, true);
        }
        return finish(resolver, rec, RunRecord.SUCCEEDED, message + (rec.published ? "; published" : ""), ctx, false);
    }

    private JobExecutionResult applyPublish(ResourceResolver resolver, InventorySettings settings, RunRecord rec, JobExecutionContext ctx)
            throws Exception {
        if (settings.publishEnabled && resolver.getResource(SnapshotStore.ROOT + "/" + SnapshotStore.MANIFEST) == null) {
            return finish(resolver, rec, RunRecord.KEPT_PREVIOUS, "Publishing is on, but there is no snapshot yet. Run a refresh first.", ctx, false);
        }
        publishOrUnpublish(resolver, settings, rec);
        return finish(resolver, rec, RunRecord.SUCCEEDED, rec.published ? "Published" : "Not published", ctx, false);
    }

    private void publishOrUnpublish(ResourceResolver resolver, InventorySettings settings, RunRecord rec) throws Exception {
        PublishService publisher = new PublishService(replicator);
        if (settings.publishEnabled) {
            String page = LibraryPage.ensure(resolver, settings);
            publisher.publish(resolver, page, SnapshotStore.currentNames(resolver));
            rec.published = true;
        } else {
            publisher.unpublish(resolver, LibraryPage.path(settings));
            rec.published = false;
        }
    }

    private JobExecutionResult finish(ResourceResolver resolver, RunRecord rec, String state, String message, JobExecutionContext ctx,
            boolean retry) {
        rec.state = state;
        rec.message = message;
        rec.finishedAt = Instant.now().toString();
        try {
            RunHistory.save(resolver, rec);
        } catch (Exception e) {
            LOG.warn("The run record could not be saved", e);
        }
        return result(state, message, ctx, retry);
    }

    /** Used when no resolver is open any more (an exception ended the run). */
    private JobExecutionResult saveAndReturn(RunRecord rec, String state, String message, JobExecutionContext ctx, boolean retry) {
        rec.state = state;
        rec.message = message;
        rec.finishedAt = Instant.now().toString();
        try (ResourceResolver resolver = resolverFactory.getServiceResourceResolver(
                Collections.<String, Object>singletonMap(ResourceResolverFactory.SUBSERVICE, SUBSERVICE))) {
            RunHistory.save(resolver, rec);
        } catch (Exception e) {
            LOG.warn("The run record could not be saved", e);
        }
        return result(state, message, ctx, retry);
    }

    private static JobExecutionResult result(String state, String message, JobExecutionContext ctx, boolean retry) {
        if (RunRecord.SUCCEEDED.equals(state) || RunRecord.KEPT_PREVIOUS.equals(state)) {
            return ctx.result().message(message).succeeded();
        }
        if (RunRecord.CANCELLED.equals(state) || !retry) {
            return ctx.result().message(message).cancelled();
        }
        return ctx.result().message(message).failed();
    }

    private static String str(Job job, String name, String fallback) {
        Object v = job.getProperty(name);
        return v == null ? fallback : String.valueOf(v);
    }
}
