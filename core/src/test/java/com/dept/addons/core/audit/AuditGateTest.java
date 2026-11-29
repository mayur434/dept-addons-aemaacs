package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Duration;
import java.time.Instant;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ValueMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** The mock repository has one session, so a real conflict between two Author pods has to be proven on an instance. */
@ExtendWith(AemContextExtension.class)
class AuditGateTest {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final Duration STALE = Duration.ofHours(3);
    private static final RunCap STAGE = RunCap.of(5, 24);

    private final AemContext context = new AemContext();

    private ResourceResolver withGate() throws PersistenceException {
        context.create().resource(AuditGate.PATH);
        context.resourceResolver().commit();
        return context.resourceResolver();
    }

    private AuditGate.Result enter(ResourceResolver resolver, String run, RunCap cap, Instant at) {
        return AuditGate.enter(resolver, run, cap, STALE, at);
    }

    private ValueMap gate() {
        return context.resourceResolver().getResource(AuditGate.PATH).getValueMap();
    }

    @Test
    void aRunTakesTheLockAndIsCounted() throws PersistenceException {
        assertEquals(AuditGate.Outcome.ENTERED, enter(withGate(), "a", STAGE, NOW).outcome);
        assertEquals("a", gate().get(AuditGate.LOCK_RUN, String.class));
        assertArrayEquals(new String[] {"a@" + NOW.toEpochMilli()}, gate().get(AuditGate.RUNS, String[].class));
    }

    @Test
    void aSecondRunIsRefusedWhileTheFirstIsActiveAndIsNotCounted() throws PersistenceException {
        ResourceResolver resolver = withGate();
        enter(resolver, "a", STAGE, NOW);
        AuditGate.Result second = enter(resolver, "b", STAGE, NOW.plusSeconds(60));
        assertEquals(AuditGate.Outcome.BUSY, second.outcome);
        assertEquals("a", second.activeRunId);
        assertEquals(1, gate().get(AuditGate.RUNS, String[].class).length);
    }

    @Test
    void theSameRunMayEnterAgainAfterARetry() throws PersistenceException {
        ResourceResolver resolver = withGate();
        enter(resolver, "a", RunCap.STRICTEST, NOW);
        assertEquals(AuditGate.Outcome.ENTERED, enter(resolver, "a", RunCap.STRICTEST, NOW.plusSeconds(60)).outcome);
        assertEquals(1, gate().get(AuditGate.RUNS, String[].class).length);
    }

    @Test
    void releasingFreesTheLockButTheRunStaysCounted() throws PersistenceException {
        ResourceResolver resolver = withGate();
        enter(resolver, "a", RunCap.STRICTEST, NOW);
        AuditGate.release(resolver, "a");
        assertNull(gate().get(AuditGate.LOCK_RUN, String.class));
        AuditGate.Result next = enter(resolver, "b", RunCap.STRICTEST, NOW.plusSeconds(60));
        assertEquals(AuditGate.Outcome.LIMIT_REACHED, next.outcome);
        assertEquals(NOW.plus(Duration.ofHours(72)), next.nextAllowedAt);
    }

    @Test
    void onlyTheHolderCanFreeTheLock() throws PersistenceException {
        ResourceResolver resolver = withGate();
        enter(resolver, "a", STAGE, NOW);
        AuditGate.release(resolver, "b");
        assertEquals("a", gate().get(AuditGate.LOCK_RUN, String.class));
    }

    @Test
    void aLockLeftByADeadRunExpires() throws PersistenceException {
        ResourceResolver resolver = withGate();
        enter(resolver, "a", STAGE, NOW);
        assertEquals(AuditGate.Outcome.BUSY, enter(resolver, "b", STAGE, NOW.plus(STALE).minusMillis(1)).outcome);
        assertEquals(AuditGate.Outcome.ENTERED, enter(resolver, "b", STAGE, NOW.plus(STALE)).outcome);
    }

    @Test
    void withoutTheGateNodeNothingStarts() {
        assertEquals(AuditGate.Outcome.UNAVAILABLE, enter(context.resourceResolver(), "a", STAGE, NOW).outcome);
    }

    @Test
    void aRefusedSaveMeansTheRunDoesNotStart() throws PersistenceException {
        ResourceResolver resolver = mock(ResourceResolver.class, delegatesTo(withGate()));
        doThrow(new PersistenceException("conflict")).when(resolver).commit();
        assertEquals(AuditGate.Outcome.UNAVAILABLE, enter(resolver, "a", STAGE, NOW).outcome);
        verify(resolver).revert();
    }

    @Test
    void aRunIdCannotCarryOtherData() throws PersistenceException {
        ResourceResolver resolver = withGate();
        for (String bad : new String[] {null, "", "a@1", "../a"}) {
            assertThrows(IllegalArgumentException.class, () -> enter(resolver, bad, STAGE, NOW));
        }
    }

    @Test
    void theStateTellsWhoHoldsTheLockAndHowManyRunsAreLeft() throws PersistenceException {
        ResourceResolver resolver = withGate();
        assertEquals(5, AuditGate.state(resolver, STAGE, STALE, NOW).runsLeft);
        enter(resolver, "a", STAGE, NOW);
        AuditGate.State state = AuditGate.state(resolver, STAGE, STALE, NOW.plusSeconds(1));
        assertEquals("a", state.activeRunId);
        assertEquals(4, state.runsLeft);
        assertNull(AuditGate.state(resolver, STAGE, STALE, NOW.plus(STALE)).activeRunId);
        assertTrue(AuditGate.holds(resolver, "a"));
        assertFalse(AuditGate.holds(resolver, "b"));
    }

    @Test
    void withoutTheGateNodeTheStateIsUnavailable() {
        assertFalse(AuditGate.state(context.resourceResolver(), STAGE, STALE, NOW).available);
    }
}
