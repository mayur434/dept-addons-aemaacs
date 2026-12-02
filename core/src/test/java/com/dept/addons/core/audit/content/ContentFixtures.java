package com.dept.addons.core.audit.content;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.day.cq.replication.ReplicationStatus;
import com.day.cq.wcm.msm.api.LiveRelationshipManager;
import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.audit.ScheduleWindow;
import com.dept.addons.core.audit.analyse.AnalyseStage;
import com.dept.addons.core.audit.component.ComponentStages;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.run.StagePipeline;
import com.dept.addons.core.audit.run.StageWork;
import io.wcm.testing.mock.aem.junit5.AemContext;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Calendar;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/** A test repository with content, and whole runs on it with the real stages and a stand-in for the searches. */
public final class ContentFixtures {

    public final AemContext context;
    public final FakeSearch search;
    public AuditLimits limits = AuditLimits.DEFAULTS;
    public int checkpointEvery = 5000;
    public BooleanSupplier jobStopped = new BooleanSupplier() {
        @Override
        public boolean getAsBoolean() {
            return false;
        }
    };
    /** A server that is never busy, and time that does not pass by itself. */
    ServerLoad server = idle();
    long nanos;
    /** The configured limit of (page, component) pairs; 0 means the maximum. */
    int configuredPairs;
    /** The configured limit of search results; 0 means none is set. */
    long configuredResults;
    /** How old the last full read may be for a run to read only what changed; 0 means every run reads everything. */
    int fullReadEveryDays;
    /** Reading the page with this number (from 1) fails, once. */
    int failAtPage;
    int pagesAsked;

    public ContentFixtures(AemContext context) {
        this.context = context;
        this.search = new FakeSearch(context.resourceResolver());
        node(AuditGate.PATH);
        node("/var/dept-addons/audit/runs");
        // as AEM does it: the last publication action recorded on the content node
        context.registerAdapter(Resource.class, ReplicationStatus.class, new Function<Resource, ReplicationStatus>() {
            @Override
            public ReplicationStatus apply(Resource resource) {
                ReplicationStatus status = mock(ReplicationStatus.class);
                when(status.isActivated()).thenReturn("Activate".equals(resource.getValueMap().get("cq:lastReplicationAction", "")));
                when(status.getLastPublished()).thenReturn(resource.getValueMap().get("cq:lastReplicated", Calendar.class));
                when(status.getLastPublishedBy()).thenThrow(new AssertionError("no user is read"));
                return status;
            }
        });
    }

    static ServerLoad idle() {
        return new ServerLoad() {
            @Override
            public double loadPerProcessor() {
                return 0.1;
            }

            @Override
            public double heapInUse() {
                return 0.2;
            }
        };
    }

    public static Map<String, Object> props(String primaryType, Object... pairs) {
        Map<String, Object> values = new HashMap<String, Object>();
        values.put("jcr:primaryType", primaryType);
        for (int i = 0; i < pairs.length; i += 2) {
            values.put((String) pairs[i], pairs[i + 1]);
        }
        return values;
    }

    /** An {@code nt:unstructured} node, creating what is above it. */
    public Resource node(String path, Object... pairs) {
        return typed(path, "nt:unstructured", pairs);
    }

    public Resource typed(String path, String primaryType, Object... pairs) {
        Resource existing = context.resourceResolver().getResource(path);
        if (existing != null) {
            existing.adaptTo(org.apache.sling.api.resource.ModifiableValueMap.class).putAll(props(primaryType, pairs));
            return existing;
        }
        return context.create().resource(path, props(primaryType, pairs));
    }

    public void component(String path, Object... pairs) {
        typed(path, "cq:Component", pairs);
    }

    public void file(String path, String text) {
        typed(path, "nt:file");
        typed(path + "/jcr:content", "nt:resource", "jcr:data",
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), "jcr:mimeType", "text/plain");
    }

    /** A page and its content node. */
    public String page(String path, Object... contentProperties) {
        typed(path, "cq:Page");
        typed(path + "/jcr:content", "cq:PageContent", contentProperties);
        return path;
    }

    public static Calendar time(int day) {
        Calendar calendar = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        calendar.clear();
        calendar.set(2026, Calendar.MARCH, day, 12, 0, 0);
        return calendar;
    }

    public void commit() {
        try {
            context.resourceResolver().commit();
        } catch (PersistenceException e) {
            throw new IllegalStateException(e);
        }
    }

    ContentStages.Environment environment() {
        return new ContentStages.Environment(AuditRuntime.Pace.of(5000, 1000, 95, 1, 60)
                .withPagePairs(configuredPairs).withSearchResults(configuredResults).withFullReadEveryDays(fullReadEveryDays), server, resolver -> search, liveCopies(), resource -> {
                    if (++pagesAsked == failAtPage) {
                        failAtPage = 0;
                        throw new IllegalStateException("The instance was restarted");
                    }
                    return language(resource);
                }, Clock.systemUTC(), () -> nanos,
                millis -> nanos += millis * 1000000L, checkpointEvery);
    }

    /**
     * AEM's way of telling a page's language needs libraries the tests do not have; this stands in for it: the first folder of
     * the path that looks like a language.
     */
    private static Locale language(Resource page) {
        for (String name : page.getPath().split("/")) {
            if (name.matches("[a-z]{2}([_-][a-zA-Z]{2})?")) {
                String[] parts = name.split("[_-]");
                return parts.length > 1 ? new Locale(parts[0], parts[1]) : new Locale(parts[0]);
            }
        }
        return null;
    }

    private static LiveRelationshipManager liveCopies() {
        LiveRelationshipManager manager = mock(LiveRelationshipManager.class);
        when(manager.hasLiveRelationship(any(Resource.class))).thenAnswer(call ->
                ((Resource) call.getArgument(0)).getValueMap().get("test:liveCopy", false));
        return manager;
    }

    public StageWork stages() {
        final StageWork components = new ComponentStages(limits, Duration.ofHours(1));
        final StageWork content = new ContentStages(limits, Duration.ofHours(1), environment());
        final StageWork analyse = new AnalyseStage();
        return new StageWork() {
            @Override
            public void run(ResourceResolver resolver, String runId, AuditStage stage, AuditRequest request, BooleanSupplier stop)
                    throws Exception {
                if (stage == AuditStage.COMPONENTS) {
                    components.run(resolver, runId, stage, request, stop);
                } else if (stage == AuditStage.ANALYSE) {
                    analyse.run(resolver, runId, stage, request, stop);
                } else if (stage != AuditStage.REPORT) {
                    content.run(resolver, runId, stage, request, stop);
                }
            }
        };
    }

    public String create(AuditRequest request) throws IOException {
        commit();
        return RunStore.create(context.resourceResolver(), request, Instant.now()).getId();
    }

    /** Runs every stage of a run through the pipeline, retrying a failed stage as the job queue would. */
    public String run(AuditRequest request) throws IOException {
        String id = create(request);
        drive(id, stages(), AuditStage.PREPARE);
        return id;
    }

    public void drive(String id, final StageWork stages, AuditStage first) {
        final Throwable[] last = new Throwable[1];
        StageWork work = (resolver, runId, stage, request, stop) -> {
            try {
                stages.run(resolver, runId, stage, request, stop);
            } catch (Exception | Error e) {
                last[0] = e;
                throw e;
            }
        };
        final LinkedList<AuditStage> queued = new LinkedList<AuditStage>();
        StagePipeline pipeline = new StagePipeline((stage, run) -> queued.add(stage),
                (resolver, run) -> Collections.<String>emptyList(), work, (resolver, request) -> null,
                (resolver, pause) -> "alert", Clock.systemUTC());
        StagePipeline.Rules rules = new StagePipeline.Rules(true, RunCap.of(10, 24), Duration.ofHours(2), Duration.ofHours(3),
                ScheduleWindow.of("Asia/Kolkata", 0, 24));
        queued.add(first);
        int retries = 0;
        while (!queued.isEmpty()) {
            AuditStage stage = queued.removeFirst();
            if (pipeline.execute(context.resourceResolver(), id, stage, rules, jobStopped, false) == StagePipeline.Outcome.RETRY) {
                if (++retries > 20) {
                    throw new AssertionError("The stage " + stage + " keeps failing", last[0]);
                }
                queued.addFirst(stage);
            }
        }
    }

    public AuditRun record(String id) {
        return RunStore.find(context.resourceResolver(), id);
    }

    public AuditResult result(String id) throws IOException {
        return RunFiles.read(context.resourceResolver(), id, AuditResult.FILE, AuditResult.class);
    }
}
