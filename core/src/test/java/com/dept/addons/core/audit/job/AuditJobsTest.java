package com.dept.addons.core.audit.job;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.day.cq.wcm.msm.api.LiveRelationshipManager;
import com.dept.addons.core.audit.AuditRunCap;
import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditRuntime;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.AuditStatus;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.Collections;
import org.apache.sling.event.jobs.Job;
import org.apache.sling.event.jobs.JobBuilder;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.event.jobs.ScheduledJobInfo;
import org.apache.sling.event.jobs.consumer.JobExecutionContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class AuditJobsTest {

    private final AemContext context = new AemContext();

    private JobManager services(String enabled) {
        context.runMode("author");
        JobManager jobs = mock(JobManager.class);
        context.registerService(JobManager.class, jobs);
        context.registerService(LiveRelationshipManager.class, mock(LiveRelationshipManager.class));
        context.registerInjectActivateService(new AuditStatus(), Collections.<String, Object>singletonMap("enabled", enabled));
        context.registerInjectActivateService(new AuditRunCap());
        context.registerInjectActivateService(new AuditRuntime());
        context.registerInjectActivateService(new com.dept.addons.core.audit.AuditScheduleRules());
        context.registerInjectActivateService(new com.dept.addons.core.audit.mail.EmailSetup());
        return jobs;
    }

    private ScheduledJobInfo existingSchedule(JobManager jobs) {
        ScheduledJobInfo old = mock(ScheduledJobInfo.class);
        when(jobs.getScheduledJobs(AuditHousekeepingJob.TOPIC, 100)).thenReturn(Collections.singletonList(old));
        return old;
    }

    @Test
    void theCleanUpIsScheduledOnceWhenTheAuditIsOn() {
        JobManager jobs = services("true");
        ScheduledJobInfo old = existingSchedule(jobs);
        JobBuilder builder = mock(JobBuilder.class, RETURNS_DEEP_STUBS);
        when(jobs.createJob(AuditHousekeepingJob.TOPIC)).thenReturn(builder);
        context.registerInjectActivateService(new AuditHousekeepingJob());
        verify(old).unschedule();
        verify(builder.schedule()).cron("0 30 3 * * ?");
    }

    @Test
    void switchedOffNothingIsScheduledAndAnOldScheduleIsRemoved() {
        JobManager jobs = services("false");
        ScheduledJobInfo old = existingSchedule(jobs);
        context.registerInjectActivateService(new AuditHousekeepingJob());
        verify(old).unschedule();
        verify(jobs, never()).createJob(anyString());
    }

    @Test
    void aJobThatNamesNoRunIsDropped() {
        services("true");
        AuditStageJob job = context.registerInjectActivateService(new AuditStageJob());
        Job message = mock(Job.class);
        when(message.getTopic()).thenReturn("dept/addons/audit/prepare");
        JobExecutionContext execution = mock(JobExecutionContext.class, RETURNS_DEEP_STUBS);
        job.process(message, execution);
        verify(execution.result().message("Not an audit stage")).cancelled();
    }

    @Test
    void aRunIsScheduledAndUnscheduledByItsId() {
        JobManager jobs = mock(JobManager.class);
        JobBuilder builder = mock(JobBuilder.class, RETURNS_DEEP_STUBS);
        when(jobs.createJob("dept/addons/audit/prepare")).thenReturn(builder);
        java.time.Instant when = java.time.Instant.parse("2026-12-01T20:00:00Z");
        StageQueues.schedule(jobs, "r1", when);
        verify(builder.properties(Collections.<String, Object>singletonMap("runId", "r1")).schedule()).at(java.util.Date.from(when));
        ScheduledJobInfo waiting = mock(ScheduledJobInfo.class);
        when(jobs.getScheduledJobs("dept/addons/audit/prepare", 100, Collections.<String, Object>singletonMap("runId", "r1")))
                .thenReturn(Collections.singletonList(waiting));
        StageQueues.unschedule(jobs, "r1");
        verify(waiting).unschedule();
    }

    @Test
    void theQueueSendsOnlyTheRunId() {
        JobManager jobs = mock(JobManager.class);
        when(jobs.addJob(anyString(), any())).thenReturn(mock(Job.class));
        assertEquals(true, StageQueues.of(jobs).add(com.dept.addons.core.audit.AuditStage.PREPARE, "r1"));
        verify(jobs).addJob("dept/addons/audit/prepare", Collections.<String, Object>singletonMap("runId", "r1"));
        verify(jobs, never()).getScheduledJobs(anyString(), anyLong());
    }

    /** A queued run met by its job while the audit is switched off: it ends there. */
    private String endARun(JobManager jobs) throws Exception {
        AuditFixtures.repository(context);
        String id = RunStore.create(context.resourceResolver(), AuditFixtures.usage("a"), java.time.Instant.now()).getId();
        AuditStageJob job = context.registerInjectActivateService(new AuditStageJob());
        Job message = mock(Job.class);
        when(message.getTopic()).thenReturn("dept/addons/audit/prepare");
        when(message.getProperty("runId", String.class)).thenReturn(id);
        JobExecutionContext execution = mock(JobExecutionContext.class, RETURNS_DEEP_STUBS);
        job.process(message, execution);
        verify(execution.result()).succeeded();
        context.resourceResolver().refresh();
        assertEquals(RunState.STOPPED, RunStore.find(context.resourceResolver(), id).getState());
        return id;
    }

    @Test
    void theCleanUpIsQueuedWhenARunEnds() throws Exception {
        JobManager jobs = services("false");
        when(jobs.addJob(anyString(), any())).thenReturn(mock(Job.class));
        String id = endARun(jobs);
        verify(jobs).addJob(AuditHousekeepingJob.TOPIC, Collections.<String, Object>singletonMap("afterRun", id));
    }

    @Test
    void aCleanUpThatCannotBeQueuedDoesNotFailTheRun() throws Exception {
        JobManager jobs = services("false");
        when(jobs.addJob(anyString(), any())).thenThrow(new IllegalStateException("no queue"));
        String id = endARun(jobs);
        verify(jobs).addJob(AuditHousekeepingJob.TOPIC, Collections.<String, Object>singletonMap("afterRun", id));
    }
}
