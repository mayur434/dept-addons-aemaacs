package com.dept.addons.core.inventory.refresh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import org.apache.sling.event.jobs.Job;
import org.junit.jupiter.api.Test;

class RunRecordsTest {

    private static Job job(String id, Job.JobState state, String message, Calendar finished) {
        Job j = mock(Job.class);
        when(j.getId()).thenReturn(id);
        when(j.getJobState()).thenReturn(state);
        when(j.getResultMessage()).thenReturn(message);
        when(j.getFinishedDate()).thenReturn(finished);
        when(j.getCreated()).thenReturn(finished);
        when(j.getProperty("trigger")).thenReturn("schedule");
        when(j.getProperty("requestedBy")).thenReturn("alice");
        return j;
    }

    @Test
    void theRunRecordInTheResultMessageIsRestored() {
        String json = "{\"state\":\"SUCCEEDED\",\"message\":\"2 component(s)\",\"components\":2,\"published\":true,"
                + "\"projects\":[{\"name\":\"acme\",\"state\":\"OK\",\"components\":2,\"message\":\"\"}],\"warnings\":[\"w\"]}";
        RunRecord r = RunRecords.of(job("j1", Job.JobState.SUCCEEDED, json, new GregorianCalendar(2026, 10, 22)));
        assertEquals("j1", r.id);
        assertEquals(RunRecord.SUCCEEDED, r.state);
        assertEquals(2, r.components);
        assertEquals("acme", r.projects.get(0).name);
        assertEquals("schedule", r.trigger);
        assertEquals("alice", r.requestedBy);
        assertEquals(Arrays.asList("w"), r.warnings);
    }

    @Test
    void aJobWithoutOurMessageStillShowsWithThePlatformsState() {
        RunRecord stopped = RunRecords.of(job("j2", Job.JobState.STOPPED, "Job stopped", new GregorianCalendar(2026, 10, 22)));
        assertEquals(RunRecord.CANCELLED, stopped.state);
        assertEquals("Job stopped", stopped.message);
        assertEquals(RunRecord.FAILED, RunRecords.of(job("j3", Job.JobState.GIVEN_UP, null, new GregorianCalendar(2026, 10, 22))).state);
        assertEquals(RunRecord.SUCCEEDED, RunRecords.of(job("j4", Job.JobState.SUCCEEDED, "plain", new GregorianCalendar(2026, 10, 22))).state);
    }

    @Test
    void aDamagedMessageDoesNotBreakTheList() {
        RunRecord r = RunRecords.of(job("j5", Job.JobState.ERROR, "{not json", new GregorianCalendar(2026, 10, 22)));
        assertEquals(RunRecord.FAILED, r.state);
        assertEquals("{not json", r.message);
    }

    @Test
    void theNewestRunsComeFirstAndTheListIsLimited() {
        List<Job> jobs = Arrays.asList(job("old", Job.JobState.SUCCEEDED, null, new GregorianCalendar(2026, 0, 1)),
                job("new", Job.JobState.SUCCEEDED, null, new GregorianCalendar(2026, 10, 1)),
                job("mid", Job.JobState.SUCCEEDED, null, new GregorianCalendar(2026, 5, 1)));
        List<RunRecord> top = RunRecords.newest(jobs, 2);
        assertEquals(Arrays.asList("new", "mid"), Arrays.asList(top.get(0).id, top.get(1).id));
    }
}
