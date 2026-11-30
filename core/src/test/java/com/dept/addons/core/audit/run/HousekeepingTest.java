package com.dept.addons.core.audit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.RunCap;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class HousekeepingTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final Duration STALE = Duration.ofHours(3);

    private final AemContext context = new AemContext();
    private final List<String> withdrawn = new ArrayList<String>();
    private final StagePipeline pipeline = new StagePipeline((stage, id) -> true, new RunNotifier() {
        @Override
        public List<String> runFinished(ResourceResolver r, AuditRun run) {
            return Collections.<String>emptyList();
        }

        @Override
        public void withdraw(ResourceResolver r, List<String> ids) {
            withdrawn.addAll(ids);
        }
    },
            null, null, null, Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void repository() {
        AuditFixtures.repository(context);
    }

    private ResourceResolver resolver() {
        return context.resourceResolver();
    }

    private String finished(Duration ago) throws PersistenceException {
        AuditRun run = RunStore.create(resolver(), AuditFixtures.usage("a"), NOW.minus(ago));
        run.finish(RunState.SUCCEEDED, "Finished.", NOW.minus(ago));
        resolver().commit();
        return run.getId();
    }

    private Housekeeping.Report clean(int keepRuns) throws PersistenceException {
        return Housekeeping.run(resolver(), pipeline, keepRuns, Duration.ofDays(90), STALE, NOW);
    }

    @Test
    void theNewestRunsAreKeptAndTheRestRemoved() throws PersistenceException {
        List<String> ids = new ArrayList<String>();
        for (int hour = 1; hour <= 5; hour++) {
            ids.add(finished(Duration.ofHours(hour)));
        }
        assertEquals(2, clean(3).deleted);
        assertNotNull(RunStore.find(resolver(), ids.get(2)));
        assertNull(RunStore.find(resolver(), ids.get(3)));
        assertNull(RunStore.find(resolver(), ids.get(4)));
    }

    @Test
    void oldRunsAreRemovedEvenWhenFew() throws PersistenceException {
        String old = finished(Duration.ofDays(91));
        String recent = finished(Duration.ofDays(89));
        assertEquals(1, clean(10).deleted);
        assertNull(RunStore.find(resolver(), old));
        assertNotNull(RunStore.find(resolver(), recent));
    }

    @Test
    void aRunThatStoppedReportingIsClosedAndItsLockFreed() throws PersistenceException {
        String lost = RunStore.create(resolver(), AuditFixtures.usage("a"), NOW.minus(Duration.ofHours(4))).getId();
        AuditGate.enter(resolver(), lost, RunCap.of(5, 24), STALE, NOW.minus(Duration.ofHours(4)));
        String waiting = RunStore.create(resolver(), AuditFixtures.usage("a"), NOW.minusSeconds(60)).getId();
        assertEquals(1, clean(10).closed);
        assertEquals(RunState.FAILED, RunStore.find(resolver(), lost).getState());
        assertEquals(RunState.QUEUED, RunStore.find(resolver(), waiting).getState());
        assertNull(AuditGate.holder(resolver()));
    }

    @Test
    void aLockWhoseRunIsGoneIsFreed() throws PersistenceException {
        AuditGate.enter(resolver(), "gone", RunCap.of(5, 24), STALE, NOW.minusSeconds(60));
        assertTrue(clean(10).lockFreed);
        assertNull(AuditGate.holder(resolver()));
    }

    @Test
    void aRunningRunIsNeverRemoved() throws PersistenceException {
        String running = RunStore.create(resolver(), AuditFixtures.usage("a"), NOW.minusSeconds(60)).getId();
        finished(Duration.ofHours(1));
        clean(1);
        assertNotNull(RunStore.find(resolver(), running));
    }

    @Test
    void aSingleCleanUpRemovesOnlySoMany() throws PersistenceException {
        for (int i = 0; i < Housekeeping.MAX_DELETIONS + 5; i++) {
            finished(Duration.ofDays(100));
        }
        assertEquals(Housekeeping.MAX_DELETIONS, clean(10).deleted);
        assertEquals(5, RunStore.list(resolver()).size());
    }

    @Test
    void aRunSomeoneAskedToDeleteIsRemovedWithItsNotifications() throws PersistenceException {
        String id = finished(Duration.ofMinutes(5));
        String other = finished(Duration.ofMinutes(10));
        RunStore.find(resolver(), id).notified(java.util.Arrays.asList("task-1", "task-2"));
        resolver().commit();
        assertTrue(RunStore.requestDelete(resolver(), id, "lead"));
        assertEquals(1, clean(10).deleted);
        assertNull(RunStore.find(resolver(), id));
        assertNotNull(RunStore.find(resolver(), other));
        assertEquals(java.util.Arrays.asList("task-1", "task-2"), withdrawn);
    }

    @Test
    void anUnfinishedRunCannotBeMarkedForDeletion() throws PersistenceException {
        String running = RunStore.create(resolver(), AuditFixtures.usage("a"), NOW).getId();
        assertTrue(!RunStore.requestDelete(resolver(), running, "lead"));
        assertTrue(!RunStore.requestDelete(resolver(), "unknown", "lead"));
    }

    @Test
    void aScheduledRunWaitsForItsTimeAndIsClosedOnlyWhenItNeverStarted() throws PersistenceException {
        String later = RunStore.create(resolver(), AuditFixtures.usage("a"), NOW.minus(Duration.ofDays(5)), NOW.plus(Duration.ofDays(1))).getId();
        String missed = RunStore.create(resolver(), AuditFixtures.usage("a"), NOW.minus(Duration.ofDays(5)), NOW.minus(Duration.ofHours(4))).getId();
        assertEquals(1, clean(10).closed);
        assertEquals(RunState.SCHEDULED, RunStore.find(resolver(), later).getState());
        assertEquals(RunState.FAILED, RunStore.find(resolver(), missed).getState());
    }

    @Test
    void oldIncidentRecordsAreRemoved() throws PersistenceException {
        context.create().resource(Housekeeping.INCIDENTS + "/old", "createdAt", NOW.minus(Duration.ofDays(91)).toEpochMilli());
        context.create().resource(Housekeeping.INCIDENTS + "/new", "createdAt", NOW.minus(Duration.ofDays(1)).toEpochMilli());
        clean(10);
        assertNull(resolver().getResource(Housekeeping.INCIDENTS + "/old"));
        assertNotNull(resolver().getResource(Housekeeping.INCIDENTS + "/new"));
    }
}
