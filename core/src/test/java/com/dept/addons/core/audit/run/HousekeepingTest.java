package com.dept.addons.core.audit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.RunCap;
import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.settings.AuditSettingsStore;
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
    private final List<String> told = new ArrayList<String>();
    private final StagePipeline pipeline = new StagePipeline((stage, id) -> true, new RunNotifier() {
        @Override
        public List<String> runFinished(ResourceResolver r, AuditRun run) {
            told.add(run.getId());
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

    private void saved(Object... properties) throws PersistenceException {
        context.create().resource(AuditSettingsStore.PATH, properties);
        resolver().commit();
    }

    private static AuditRequest of(String project) {
        return AuditRequest.builder(AuditFocus.CODE_HEALTH, "a").project(project).build(AuditLimits.DEFAULTS);
    }

    private String succeeded(String project, Duration ago) throws PersistenceException {
        AuditRun run = RunStore.create(resolver(), of(project), NOW.minus(ago));
        run.finish(RunState.SUCCEEDED, "Finished.", NOW.minus(ago));
        resolver().commit();
        return run.getId();
    }

    @Test
    void theSavedSettingsDecideWhatIsKept() throws PersistenceException {
        saved("keepRuns", 2L, "keepDays", 30L);
        String first = finished(Duration.ofHours(1));
        String second = finished(Duration.ofHours(2));
        String third = finished(Duration.ofHours(3));
        assertEquals(1, clean(10).deleted);
        assertNull(RunStore.find(resolver(), third));
        resolver().delete(resolver().getResource(RunStore.ROOT + "/" + second));
        String old = finished(Duration.ofDays(31));
        assertEquals(1, clean(10).deleted);
        assertNull(RunStore.find(resolver(), old));
        assertNotNull(RunStore.find(resolver(), first));
    }

    @Test
    void theConfigurationDecidesWhereTheSettingsSayNothing() throws PersistenceException {
        saved("keepDays", 365L);
        finished(Duration.ofHours(1));
        finished(Duration.ofDays(100));
        String third = finished(Duration.ofDays(101));
        assertEquals(1, clean(2).deleted);
        assertNull(RunStore.find(resolver(), third));
    }

    @Test
    void aWaitingOrRunningRunKeepsTheEarlierResultsOfItsProjects() throws PersistenceException {
        String sameProject = succeeded("brand-a", Duration.ofDays(100));
        String otherProject = succeeded("brand-b", Duration.ofDays(100));
        String queued = RunStore.create(resolver(), of("brand-a"), NOW.minusSeconds(60)).getId();
        assertEquals(1, clean(10).deleted);
        assertNotNull(RunStore.find(resolver(), sameProject));
        assertNull(RunStore.find(resolver(), otherProject));
        RunStore.find(resolver(), queued).finish(RunState.STOPPED, "Stopped.", NOW);
        resolver().commit();
        assertEquals(1, clean(10).deleted);
        assertNull(RunStore.find(resolver(), sameProject));
    }

    @Test
    void aSourceOfAnUnfinishedRunIsNeitherExpiredNorDeletedOnRequest() throws PersistenceException {
        String source = succeeded("brand-b", Duration.ofDays(100));
        RunStore.requestDelete(resolver(), source, "lead");
        String derived = RunStore.create(resolver(), of("brand-a"), NOW, NOW.plus(Duration.ofDays(1))).getId();
        RunStore.recordSources(resolver(), derived, Collections.singletonList(source));
        assertEquals(0, clean(10).deleted);
        assertNotNull(RunStore.find(resolver(), source));
        RunStore.find(resolver(), derived).finish(RunState.STOPPED, "Cancelled.", NOW);
        resolver().commit();
        assertEquals(1, clean(10).deleted);
        assertNull(RunStore.find(resolver(), source));
    }

    @Test
    void aScheduledRunDoesNotHoldUpTheCleanUp() throws PersistenceException {
        String old = succeeded("brand-a", Duration.ofDays(100));
        RunStore.create(resolver(), of("brand-a"), NOW, NOW.plus(Duration.ofDays(20)));
        assertEquals(1, clean(10).deleted);
        assertNull(RunStore.find(resolver(), old));
    }

    @Test
    void anEmailThatNeverReportedIsGivenUpAndRecordedWithoutAnotherMessage() throws PersistenceException {
        String waiting = succeeded("brand-a", Duration.ofHours(5));
        RunStore.recordEmail(resolver(), waiting, EmailState.REQUESTED, "Waiting.", 0, NOW.minus(Duration.ofHours(5)));
        String sending = succeeded("brand-a", Duration.ofHours(4));
        RunStore.recordEmail(resolver(), sending, EmailState.SENDING, "Sending.", 0, NOW.minus(Duration.ofHours(4)));
        String recent = succeeded("brand-a", Duration.ofMinutes(5));
        RunStore.recordEmail(resolver(), recent, EmailState.REQUESTED, "Waiting.", 0, NOW.minus(Duration.ofMinutes(5)));
        assertEquals(2, clean(10).emailsClosed);
        assertEquals(EmailState.FAILED, RunStore.find(resolver(), waiting).getEmailState());
        assertTrue(RunStore.find(resolver(), sending).getEmailMessage().startsWith("It is not known"));
        assertEquals(EmailState.REQUESTED, RunStore.find(resolver(), recent).getEmailState());
        // only the one message about the end of each run, and none about its email
        assertEquals(3, told.size(), told.toString());
        assertEquals(0, clean(10).emailsClosed);
        assertEquals(3, told.size(), told.toString());
    }

    @Test
    void aRunNobodyWasToldAboutIsToldOnceWhileTheNewsIsFresh() throws PersistenceException {
        String fresh = succeeded("brand-a", Duration.ofHours(1));
        succeeded("brand-b", Housekeeping.TELL_FOR.plusHours(1));
        clean(10);
        clean(10);
        assertEquals(Collections.singletonList(fresh), told);
    }

    @Test
    void oldIncidentRecordsAreRemoved() throws PersistenceException {
        context.create().resource(Housekeeping.INCIDENTS + "/old", "createdAt", NOW.minus(Duration.ofDays(91)).toEpochMilli());
        context.create().resource(Housekeeping.INCIDENTS + "/new", "createdAt", NOW.minus(Duration.ofDays(1)).toEpochMilli());
        clean(10);
        assertNull(resolver().getResource(Housekeeping.INCIDENTS + "/old"));
        assertNotNull(resolver().getResource(Housekeeping.INCIDENTS + "/new"));
    }

    private String derived(String source, Duration ago, RunState state) throws PersistenceException {
        AuditRun run = RunStore.createDerived(resolver(), of("brand-a"), source, NOW.minus(ago), NOW.minus(ago));
        if (state != null) {
            run.finish(state, "Over.", NOW.minus(ago));
            resolver().commit();
        }
        return run.getId();
    }

    private String unsuccessful(RunState state, Duration ago) throws PersistenceException {
        AuditRun run = RunStore.create(resolver(), of("brand-a"), NOW.minus(ago));
        run.finish(state, "Over.", NOW.minus(ago));
        resolver().commit();
        return run.getId();
    }

    @Test
    void derivedAndUnsuccessfulRunsNeverPushOutARunThatReadTheContent() throws PersistenceException {
        String source = succeeded("brand-a", Duration.ofDays(2));
        String oldDerived = derived(source, Duration.ofHours(9), RunState.SUCCEEDED);
        String newDerived = derived(source, Duration.ofHours(8), RunState.SUCCEEDED);
        String failed = unsuccessful(RunState.FAILED, Duration.ofHours(7));
        String stopped = unsuccessful(RunState.STOPPED, Duration.ofHours(6));
        String refused = unsuccessful(RunState.REJECTED, Duration.ofHours(5));
        String failedDerived = derived(source, Duration.ofHours(4), RunState.FAILED);
        assertEquals(4, clean(1).deleted);
        assertNotNull(RunStore.find(resolver(), source));
        assertNull(RunStore.find(resolver(), oldDerived));
        assertNotNull(RunStore.find(resolver(), newDerived));
        for (String gone : new String[] {failed, stopped, refused}) {
            assertNull(RunStore.find(resolver(), gone));
        }
        assertNotNull(RunStore.find(resolver(), failedDerived));
    }

    @Test
    void theRunThatEndedLastIsKeptEvenWhenItWasStoredFirst() throws PersistenceException {
        AuditRun scheduled = RunStore.create(resolver(), of("brand-a"), NOW.minus(Duration.ofDays(20)));
        String earlier = succeeded("brand-a", Duration.ofDays(2));
        scheduled.finish(RunState.SUCCEEDED, "Finished.", NOW.minusSeconds(60));
        resolver().commit();
        assertEquals(1, clean(1).deleted);
        assertNotNull(RunStore.find(resolver(), scheduled.getId()));
        assertNull(RunStore.find(resolver(), earlier));
    }

    @Test
    void theSourceOfAWaitingDerivedRunStaysEvenBeforeItIsListedAsOne() throws PersistenceException {
        String source = succeeded("brand-b", Duration.ofDays(100));
        derived(source, Duration.ofMinutes(1), null);
        assertEquals(0, clean(1).deleted);
        assertNotNull(RunStore.find(resolver(), source));
    }

    @Test
    void aDeletionThatARunHeldUpHappensAtTheCleanUpAfterThatRunEnded() throws PersistenceException {
        String wanted = succeeded("brand-a", Duration.ofHours(2));
        String queued = RunStore.create(resolver(), of("brand-a"), NOW.minusSeconds(60)).getId();
        assertTrue(RunStore.requestDelete(resolver(), wanted, "lead"));
        assertEquals(0, clean(10).deleted);
        pipeline.abandon(resolver(), queued, "Over.");
        assertEquals(1, clean(10).deleted);
        assertNull(RunStore.find(resolver(), wanted));
    }
}
