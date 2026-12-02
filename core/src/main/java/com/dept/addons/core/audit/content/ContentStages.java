package com.dept.addons.core.audit.content;

import com.day.cq.wcm.api.Page;
import com.day.cq.wcm.msm.api.LiveRelationshipManager;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.component.ComponentAnalysis;
import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.component.ComponentStages;
import com.dept.addons.core.audit.query.ContentSearch;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StageWork;
import com.dept.addons.core.common.run.RunBudget;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;
import javax.jcr.RepositoryException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The usage, templates and fragments stages. They read content and configuration and store what they found; the analyse
 * stage draws the conclusions. What an earlier stage of the same run already read is not read again:
 * <ul>
 * <li>usage: the nodes of each resource type, then the pages, then the templates and policies;</li>
 * <li>templates: the pages, then the templates and policies;</li>
 * <li>fragments: the components inside the fragments (unless usage read them), the pages, the templates, then the places
 * that include a fragment.</li>
 * </ul>
 * Each stage saves checkpoints, so a repeated stage goes on where the last one stopped.
 */
public final class ContentStages implements StageWork {

    private static final Logger LOG = LoggerFactory.getLogger(ContentStages.class);

    /** What the stages need from the instance they run on. */
    public static final class Environment {

        static final int CHECKPOINT_EVERY = 5000;

        private static final Function<Resource, Locale> PAGE_LANGUAGE = new Function<Resource, Locale>() {
            @Override
            public Locale apply(Resource resource) {
                return PageLanguage.of(resource.adaptTo(Page.class));
            }
        };

        final AuditRuntime.Pace pace;
        final ServerLoad server;
        final Function<ResourceResolver, ContentSearch> search;
        final LiveRelationshipManager liveCopies;
        final Function<Resource, Locale> languages;
        final Clock clock;
        final LongSupplier nanoClock;
        final RunBudget.Sleeper sleeper;
        final int checkpointEvery;

        public Environment(AuditRuntime.Pace pace, ServerLoad server, Function<ResourceResolver, ContentSearch> search,
                LiveRelationshipManager liveCopies) {
            this(pace, server, search, liveCopies, PAGE_LANGUAGE, Clock.systemUTC(), new LongSupplier() {
                @Override
                public long getAsLong() {
                    return System.nanoTime();
                }
            }, new RunBudget.Sleeper() {
                @Override
                public void sleep(long millis) throws InterruptedException {
                    Thread.sleep(millis);
                }
            }, CHECKPOINT_EVERY);
        }

        Environment(AuditRuntime.Pace pace, ServerLoad server, Function<ResourceResolver, ContentSearch> search,
                LiveRelationshipManager liveCopies, Function<Resource, Locale> languages, Clock clock, LongSupplier nanoClock,
                RunBudget.Sleeper sleeper, int checkpointEvery) {
            this.pace = pace;
            this.server = server;
            this.search = search;
            this.liveCopies = liveCopies;
            this.languages = languages;
            this.clock = clock;
            this.nanoClock = nanoClock;
            this.sleeper = sleeper;
            this.checkpointEvery = checkpointEvery;
        }
    }

    private final AuditLimits limits;
    private final Duration maxRunTime;
    private final Environment environment;

    public ContentStages(AuditLimits limits, Duration maxRunTime, Environment environment) {
        this.limits = limits;
        this.maxRunTime = maxRunTime;
        this.environment = environment;
    }

    /** @throws EndRun if the run cannot go on and repeating the stage would not help */
    @Override
    public void run(ResourceResolver resolver, String runId, AuditStage stage, AuditRequest request, BooleanSupplier stop)
            throws IOException, RepositoryException {
        List<AuditStage> plan = request.plan();
        if (!plan.contains(stage)) {
            LOG.info("Audit run {}: stage {} is not part of this run", runId, stage.getId());
            return;
        }
        StageData data = StageData.open(resolver, runId, environment.checkpointEvery);
        if (data.state.contentReadAt.isEmpty()) {
            data.state.contentReadAt = environment.clock.instant().toString();
        }
        Reading reading = new Reading(resolver, request, configured(limits, environment.pace).withPagePairs(environment.pace.pagePairs), data, stop, environment, maxRunTime, remaining(resolver, runId));
        reading.base = chooseBase(resolver, runId, request, stage, data.state);
        Partitions partitions = new Partitions(reading);
        PageReader pages = new PageReader(reading, partitions, environment);
        TemplateReader templates = new TemplateReader(reading);
        Samples.choose(reading);
        switch (stage) {
            case USAGE:
                if (reading.base != null) {
                    // which pages changed decides what is read of the usage
                    pages.read();
                }
                readUsage(resolver, runId, reading, partitions);
                pages.read();
                templates.read();
                break;
            case TEMPLATES:
                pages.read();
                templates.read();
                break;
            case FRAGMENTS:
                if (!plan.contains(AuditStage.USAGE)) {
                    if (reading.base != null) {
                        pages.read();
                    }
                    // only what is inside the fragments themselves
                    new UsageReader(reading, partitions).read(request.getExperienceFragmentRoots(), null, null);
                }
                pages.read();
                templates.read();
                new ReferenceReader(reading, partitions).read();
                break;
            default:
                return;
        }
        data.checkpoint();
        LOG.info("Audit run {}: stage {} done ({} pages, {} search results, {} pauses so far)", runId, stage.getId(),
                Integer.valueOf(data.state.pagesRead), Long.valueOf(data.state.indexHits), Integer.valueOf(data.state.pauses));
    }

    /**
     * The earlier run this run reads from, decided once for the run: the first stage that reads usage looks for one, a later
     * stage or a repeated one goes on with the same. A run that cannot be read from, or an earlier run that is not there any
     * more, means that everything is read.
     */
    private ReadBase.Base chooseBase(ResourceResolver resolver, String runId, AuditRequest request, AuditStage stage,
            ContentData.State state) throws IOException {
        boolean reads = stage == AuditStage.USAGE || stage == AuditStage.FRAGMENTS && !request.plan().contains(AuditStage.USAGE);
        if (!reads) {
            return null;
        }
        if (state.baseDecided) {
            return state.baseRun.isEmpty() ? null : ReadBase.of(resolver, state.baseRun);
        }
        ReadBase.Base base = ReadBase.find(resolver, runId, request, environment.pace.fullReadEveryDays, environment.clock.instant());
        // the earlier run must stay while this one reads from it; with something unsaved the record cannot be changed safely
        if (base != null && !resolver.hasChanges()) {
            try {
                RunStore.recordSources(resolver, runId, java.util.Collections.singletonList(base.runId));
            } catch (org.apache.sling.api.resource.PersistenceException e) {
                LOG.warn("Audit run {}: the earlier run {} could not be reserved; everything is read", runId, base.runId, e);
                base = null;
            }
        } else {
            base = null;
        }
        state.baseDecided = true;
        state.baseRun = base == null ? "" : base.runId;
        state.fullReadAt = base == null ? "" : base.facts.fullReadAt;
        return base;
    }

    private void readUsage(ResourceResolver resolver, String runId, Reading reading, Partitions partitions)
            throws IOException, RepositoryException {
        AuditRequest request = reading.request;
        List<ComponentInfo> components = ComponentStages.stored(resolver, runId);
        Set<String> projectTypes = new HashSet<String>();
        for (ComponentInfo c : components) {
            projectTypes.add(c.resourceType);
        }
        Set<String> wanted = null;
        if (!request.getComponents().isEmpty() || !request.getComponentGroups().isEmpty()) {
            // the chosen components, and every component built on one: their instances are the indirect use of the chosen
            Set<String> chosen = new HashSet<String>();
            for (ComponentInfo c : components) {
                if (ComponentAnalysis.selected(c, request.getComponents(), request.getComponentGroups())) {
                    chosen.add(c.resourceType);
                }
            }
            wanted = new HashSet<String>(chosen);
            for (ComponentInfo c : components) {
                for (String ancestor : c.superTypeChain) {
                    if (chosen.contains(ancestor)) {
                        wanted.add(c.resourceType);
                    }
                }
            }
        }
        new UsageReader(reading, partitions).read(reading.readFolders(), wanted, wanted == null ? projectTypes : null);
    }

    /** The limits of the code, with the number of search results the environment is configured for, if it is. */
    private static AuditLimits configured(AuditLimits limits, AuditRuntime.Pace pace) {
        return pace.searchResults > 0 ? limits.withIndexHits(pace.searchResults) : limits;
    }

    /** The time this run has left; the pipeline checks the same limit between stages. */
    private Duration remaining(ResourceResolver resolver, String runId) {
        AuditRun run = RunStore.find(resolver, runId);
        Instant started = run == null ? null : run.getStartedAt();
        return started == null ? maxRunTime : maxRunTime.minus(Duration.between(started, environment.clock.instant()));
    }
}
