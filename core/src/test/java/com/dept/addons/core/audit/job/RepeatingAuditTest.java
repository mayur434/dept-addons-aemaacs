package com.dept.addons.core.audit.job;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditStatus;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.sling.event.jobs.Job;
import org.apache.sling.event.jobs.JobBuilder;
import org.apache.sling.event.jobs.JobManager;
import org.apache.sling.event.jobs.ScheduledJobInfo;
import org.apache.sling.event.jobs.consumer.JobExecutionContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.osgi.service.component.ComponentConstants;

@ExtendWith(AemContextExtension.class)
class RepeatingAuditTest {

    private static final Map<String, Object> NAMED = Collections.<String, Object>singletonMap("repeatingAudit", "weekly");
    private static final String CRON = "0 0 2 ? * MON";

    private final AemContext context = new AemContext();
    private JobManager jobs;
    private JobBuilder builder;

    private void environment(String enabled, String... runModes) {
        context.runMode(runModes);
        jobs = mock(JobManager.class);
        builder = mock(JobBuilder.class, RETURNS_DEEP_STUBS);
        when(jobs.createJob(RepeatingAudit.TOPIC)).thenReturn(builder);
        context.registerService(JobManager.class, jobs);
        context.registerInjectActivateService(new AuditStatus(), Collections.<String, Object>singletonMap("enabled", enabled));
    }

    private static Map<String, Object> weekly() {
        Map<String, Object> config = new HashMap<String, Object>();
        config.put("name", "weekly");
        config.put("cron", CRON);
        config.put("projects", new String[] {"site"});
        config.put("contentRoots", new String[] {"/content/site"});
        return config;
    }

    private RepeatingAudit configured(Map<String, Object> config) {
        return context.registerInjectActivateService(new RepeatingAudit(), config);
    }

    private ScheduledJobInfo existingSchedule() {
        ScheduledJobInfo old = mock(ScheduledJobInfo.class);
        when(jobs.getScheduledJobs(RepeatingAudit.TOPIC, 100, NAMED)).thenReturn(Collections.singletonList(old));
        return old;
    }

    @Test
    void aValidAuditIsScheduledOnceByItsName() {
        environment("true", "author", "stage");
        ScheduledJobInfo old = existingSchedule();
        RepeatingAudit audit = configured(weekly());
        assertNull(audit.getProblem());
        verify(old).unschedule();
        verify(builder.properties(NAMED).schedule()).cron(CRON);
        assertEquals("dept-addons-audit-admins", audit.getRequest().getRequestedBy());
    }

    @Test
    void anAuthorWithoutAnEnvironmentRunModeMayRepeat() {
        environment("true", "author");
        assertNull(configured(weekly()).getProblem());
    }

    @Test
    void theNextStartComesFromTheSchedule() {
        environment("true", "author", "dev");
        RepeatingAudit audit = configured(weekly());
        ScheduledJobInfo scheduled = existingSchedule();
        Instant monday = Instant.parse("2026-12-07T02:00:00Z");
        when(scheduled.getNextScheduledExecution()).thenReturn(Date.from(monday));
        assertEquals(monday, audit.nextStart());
    }

    @Test
    void productionNeverRepeats() {
        environment("true", "author", "prod");
        ScheduledJobInfo old = existingSchedule();
        RepeatingAudit audit = configured(weekly());
        assertEquals(RepeatingAudit.ON_PRODUCTION, audit.getProblem());
        verify(old).unschedule();
        verify(jobs, never()).createJob(anyString());
        assertNull(audit.nextStart());
    }

    @Test
    void switchedOffNothingIsScheduled() {
        environment("false", "author", "dev");
        ScheduledJobInfo old = existingSchedule();
        assertNull(configured(weekly()).getProblem());
        verify(old).unschedule();
        verify(jobs, never()).createJob(anyString());
    }

    @Test
    void anUnusableConfigurationSaysWhyAndIsNotScheduled() {
        environment("true", "author", "dev");
        Map<String, Object> config = weekly();
        config.put("name", "every Monday!");
        assertEquals(RepeatingAudit.BAD_NAME, configured(config).getProblem());
        config = weekly();
        config.remove("cron");
        assertEquals(RepeatingAudit.NO_TIMETABLE, configured(config).getProblem());
        config = weekly();
        config.remove("projects");
        RepeatingAudit without = configured(config);
        assertNotNull(without.getProblem());
        assertNull(without.getRequest());
        config = weekly();
        config.put("contentRoots", new String[] {"/apps/site"});
        assertNotNull(configured(config).getProblem());
        verify(jobs, never()).createJob(anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void aTimetableTheSchedulerRefusesIsReported() {
        environment("true", "author", "dev");
        doRefuse();
        assertEquals(RepeatingAudit.BAD_TIMETABLE, configured(weekly()).getProblem());
    }

    @SuppressWarnings("unchecked")
    private void doRefuse() {
        JobBuilder.ScheduleBuilder schedule = builder.properties(NAMED).schedule().cron(CRON);
        org.mockito.Mockito.doAnswer(call -> {
            ((List<String>) call.getArgument(0)).add("bad expression");
            return null;
        }).when(schedule).add(any(List.class));
    }

    @Test
    void onlyARemovedConfigurationTakesItsScheduleAlong() {
        environment("true", "author", "dev");
        RepeatingAudit audit = configured(weekly());
        ScheduledJobInfo current = existingSchedule();
        audit.deactivate(ComponentConstants.DEACTIVATION_REASON_BUNDLE_STOPPED);
        verify(current, never()).unschedule();
        audit.deactivate(ComponentConstants.DEACTIVATION_REASON_CONFIGURATION_DELETED);
        verify(current).unschedule();
    }

    // ------------------------------------------------------------- the start

    private RepeatingAuditJob executor() {
        AuditFixtures.repository(context);
        return context.registerInjectActivateService(new RepeatingAuditJob());
    }

    private JobExecutionContext fire(RepeatingAuditJob executor, String name) {
        Job message = mock(Job.class);
        when(message.getProperty("repeatingAudit", String.class)).thenReturn(name);
        JobExecutionContext execution = mock(JobExecutionContext.class, RETURNS_DEEP_STUBS);
        executor.process(message, execution);
        context.resourceResolver().refresh();
        return execution;
    }

    private List<AuditRun> runs() {
        return RunStore.list(context.resourceResolver());
    }

    @Test
    void whenTheTimetableSaysSoOneRunIsQueued() {
        environment("true", "author", "stage");
        configured(weekly());
        when(jobs.addJob(anyString(), any())).thenReturn(mock(Job.class));
        fire(executor(), "weekly");
        assertEquals(1, runs().size());
        AuditRun run = runs().get(0);
        assertEquals(RunState.QUEUED, run.getState());
        assertEquals("weekly", run.getRepeating());
        assertEquals("dept-addons-audit-admins", run.getRequestedBy());
        verify(jobs).addJob("dept/addons/audit/prepare", Collections.<String, Object>singletonMap("runId", run.getId()));
    }

    @Test
    void aSecondStartWithinAnHourIsSkipped() {
        environment("true", "author", "stage");
        configured(weekly());
        when(jobs.addJob(anyString(), any())).thenReturn(mock(Job.class));
        RepeatingAuditJob executor = executor();
        fire(executor, "weekly");
        fire(executor, "weekly");
        assertEquals(1, runs().size());
        verify(jobs, times(1)).addJob(anyString(), any());
    }

    @Test
    void aRunThatCannotBeQueuedIsClosed() {
        environment("true", "author", "stage");
        configured(weekly());
        fire(executor(), "weekly");
        assertEquals(RunState.FAILED, runs().get(0).getState());
    }

    @Test
    void nothingStartsOnProductionEvenIfAScheduleIsLeftOver() {
        environment("true", "author", "prod");
        configured(weekly());
        JobExecutionContext execution = fire(executor(), "weekly");
        assertEquals(Collections.emptyList(), runs());
        verify(execution.result().message("Not started: " + RepeatingAudit.ON_PRODUCTION)).cancelled();
    }

    @Test
    void nothingStartsWhileSwitchedOff() {
        environment("false", "author", "dev");
        configured(weekly());
        fire(executor(), "weekly");
        assertEquals(Collections.emptyList(), runs());
    }

    @Test
    void anUnknownOrDoubledNameStartsNothing() {
        environment("true", "author", "dev");
        configured(weekly());
        RepeatingAuditJob executor = executor();
        fire(executor, "daily");
        configured(weekly());
        JobExecutionContext execution = fire(executor, "weekly");
        assertEquals(Collections.emptyList(), runs());
        verify(execution.result().message("Not one repeating audit of this name")).cancelled();
    }
}
