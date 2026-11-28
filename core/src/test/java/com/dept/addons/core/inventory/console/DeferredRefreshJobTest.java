package com.dept.addons.core.inventory.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dept.addons.core.inventory.refresh.RefreshJob;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Map;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;
import org.apache.sling.event.jobs.Job;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.event.jobs.consumer.JobExecutionContext;
import org.apache.sling.event.jobs.consumer.JobExecutionResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

/** The executor of a waiting refresh, with the platform's job services replaced: what it does at the due time, case by case. */
@ExtendWith(AemContextExtension.class)
class DeferredRefreshJobTest {

    private static final Instant REQUESTED = Instant.parse("2026-11-28T10:00:00Z");
    private static final Instant DUE = Instant.parse("2026-11-28T13:00:05Z");

    private final AemContext context = new AemContext();
    private final DeferredRefreshJob job = new DeferredRefreshJob();
    private final JobExecutionResult started = mock(JobExecutionResult.class);
    private final JobExecutionResult cancelled = mock(JobExecutionResult.class);
    private final JobExecutionResult succeeded = mock(JobExecutionResult.class);
    private final JobExecutionContext ctx = mock(JobExecutionContext.class);
    private final JobExecutionContext.ResultBuilder builder = mock(JobExecutionContext.ResultBuilder.class);
    private final Job scheduledJob = mock(Job.class);
    private final Job newJob = mock(Job.class);
    private JobManager jobManager;
    private final List<Job> active = new ArrayList<Job>();
    private final List<Job> queued = new ArrayList<Job>();
    private Job queuedByTest = newJob;

    @BeforeEach
    void wire() throws Exception {
        ResourceResolver resolver = spy(context.resourceResolver());
        doNothing().when(resolver).close(); // the executor closes its resolver; the test still has to read it
        ResourceResolverFactory factory = mock(ResourceResolverFactory.class);
        when(factory.getServiceResourceResolver(anyMap())).thenReturn(resolver);
        jobManager = mock(JobManager.class, invocation -> {
            String name = invocation.getMethod().getName();
            if (name.equals("findJobs")) {
                JobManager.QueryType type = (JobManager.QueryType) invocation.getArguments()[0];
                return type == JobManager.QueryType.ACTIVE ? active : type == JobManager.QueryType.QUEUED ? queued : new ArrayList<Job>();
            }
            if (name.equals("addJob")) {
                return queuedByTest;
            }
            return null;
        });
        set("resolverFactory", factory);
        set("jobManager", jobManager);
        when(ctx.result()).thenReturn(builder);
        when(builder.message(anyString())).thenReturn(builder);
        when(builder.succeeded()).thenReturn(succeeded);
        when(builder.cancelled()).thenReturn(cancelled);
        when(scheduledJob.getProperty("requestId")).thenReturn("req-1");
    }

    private void set(String field, Object value) throws Exception {
        Field f = DeferredRefreshJob.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(job, value);
    }

    private void waiting() throws Exception {
        ManualRefreshState.write(context.resourceResolver(), REQUESTED.minusSeconds(1800), "earlier");
        ManualRefreshState.setPending(context.resourceResolver(), new ManualRefreshState.Pending("req-1", "maria", REQUESTED, DUE));
    }

    private static Job refreshJob(Instant created, Instant processingStarted, String action) {
        Job j = mock(Job.class);
        Calendar c = GregorianCalendar.from(created.atZone(java.time.ZoneId.of("UTC")));
        when(j.getCreated()).thenReturn(c);
        if (processingStarted != null) {
            when(j.getProcessingStarted()).thenReturn(GregorianCalendar.from(processingStarted.atZone(java.time.ZoneId.of("UTC"))));
        }
        when(j.getProperty(RefreshJob.ACTION)).thenReturn(action);
        when(j.getProperty("trigger")).thenReturn("schedule");
        return j;
    }

    @Test
    void anUnchallengedRequestStartsTheRefreshAndCountsAsTheWindowsManualRefresh() throws Exception {
        waiting();
        JobExecutionResult r = job.process(scheduledJob, ctx);
        assertSame(succeeded, r);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> props = ArgumentCaptor.forClass(Map.class);
        verify(jobManager).addJob(eq(RefreshJob.TOPIC), props.capture());
        assertEquals("deferred", props.getValue().get("trigger"));
        assertEquals("maria", props.getValue().get("requestedBy"));

        ManualRefreshState.Snapshot s = ManualRefreshState.snapshot(context.resourceResolver());
        assertNull(s.pending, "the request is gone");
        assertEquals("maria", s.marker.by, "the person who asked is the one the window is counted for");
        assertTrue(s.marker.at.isAfter(REQUESTED), "the window starts again from now");
        assertEquals("ran", s.outcome.kind);
    }

    @Test
    void ifTheRefreshCannotBeQueuedTheWindowIsNotUsedUpAndTheFailureIsRecorded() throws Exception {
        waiting();
        queuedByTest = null;
        JobExecutionResult r = job.process(scheduledJob, ctx);
        assertSame(cancelled, r);
        ManualRefreshState.Snapshot s = ManualRefreshState.snapshot(context.resourceResolver());
        assertEquals(REQUESTED.minusSeconds(1800), s.marker.at, "the earlier manual refresh is still the last one");
        assertEquals("earlier", s.marker.by);
        assertNull(s.pending);
        assertEquals("failed", s.outcome.kind);
        assertNotNull(s.outcome.reason);
    }

    @Test
    void aRequestThatWasCancelledDoesNothing() throws Exception {
        ManualRefreshState.write(context.resourceResolver(), REQUESTED.minusSeconds(1800), "earlier");
        JobExecutionResult r = job.process(scheduledJob, ctx);
        assertSame(succeeded, r);
        verify(jobManager, never()).addJob(anyString(), anyMap());
    }

    @Test
    void aJobOfAReplacedRequestDoesNothing() throws Exception {
        waiting();
        when(scheduledJob.getProperty("requestId")).thenReturn("an-older-request");
        job.process(scheduledJob, ctx);
        verify(jobManager, never()).addJob(anyString(), anyMap());
        assertNotNull(ManualRefreshState.pending(context.resourceResolver()), "the current request is untouched");
    }

    @Test
    void aRefreshThatFinishedAfterTheRequestMakesItUnnecessary() throws Exception {
        waiting();
        // the newest finished refresh is read from the job history; a refresh that is running is the case below
        active.add(refreshJob(REQUESTED.plusSeconds(600), REQUESTED.plusSeconds(601), null));
        job.process(scheduledJob, ctx);
        verify(jobManager, never()).addJob(anyString(), anyMap());
        ManualRefreshState.Snapshot s = ManualRefreshState.snapshot(context.resourceResolver());
        assertEquals("skipped", s.outcome.kind);
        assertEquals(REQUESTED.plusSeconds(601), s.outcome.refreshAt);
        assertEquals("schedule", s.outcome.refreshTrigger);
        assertEquals(REQUESTED.minusSeconds(1800), s.marker.at, "nothing ran, so the window is not moved");
        assertNull(s.pending);
    }

    @Test
    void aRefreshWaitingInTheQueueCountsToo() throws Exception {
        waiting();
        queued.add(refreshJob(REQUESTED.plusSeconds(60), null, null));
        job.process(scheduledJob, ctx);
        verify(jobManager, never()).addJob(anyString(), anyMap());
        assertEquals("skipped", ManualRefreshState.snapshot(context.resourceResolver()).outcome.kind);
    }

    @Test
    void theLightJobsForPublishingAndTemplatesAreNotRefreshes() throws Exception {
        waiting();
        active.add(refreshJob(REQUESTED.plusSeconds(60), REQUESTED.plusSeconds(61), RefreshJob.APPLY_PUBLISH));
        queued.add(refreshJob(REQUESTED.plusSeconds(90), null, RefreshJob.APPLY_TEMPLATE));
        job.process(scheduledJob, ctx);
        verify(jobManager).addJob(eq(RefreshJob.TOPIC), anyMap());
        assertEquals("ran", ManualRefreshState.snapshot(context.resourceResolver()).outcome.kind);
    }

    @Test
    void aRefreshThatStartedBeforeTheRequestDoesNotCover() throws Exception {
        waiting();
        active.add(refreshJob(REQUESTED.minusSeconds(120), REQUESTED.minusSeconds(100), null));
        job.process(scheduledJob, ctx);
        verify(jobManager).addJob(eq(RefreshJob.TOPIC), anyMap());
    }

    @Test
    void anUnexpectedFailureIsReportedNotThrown() throws Exception {
        waiting();
        set("resolverFactory", mock(ResourceResolverFactory.class, invocation -> {
            throw new IllegalStateException("repository unavailable");
        }));
        assertSame(cancelled, job.process(scheduledJob, ctx));
    }
}
