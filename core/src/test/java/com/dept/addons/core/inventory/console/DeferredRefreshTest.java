package com.dept.addons.core.inventory.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class DeferredRefreshTest {

    private static final Instant REQUESTED = Instant.parse("2026-11-28T10:00:00Z");
    private static final Instant DUE = Instant.parse("2026-11-28T13:00:05Z");
    private final ManualRefreshState.Pending pending = new ManualRefreshState.Pending("req-1", "admin", REQUESTED, DUE);

    @Test
    void itIsDueAFewSecondsAfterTheWindowOpens() {
        assertEquals(Instant.parse("2026-11-28T13:00:05Z"), DeferredRefresh.dueAt(Instant.parse("2026-11-28T13:00:00Z")));
    }

    @Test
    void aCurrentRequestWithNothingNewerRuns() {
        assertEquals(DeferredRefresh.Action.RUN, DeferredRefresh.decide(pending, "req-1", null));
        assertEquals(DeferredRefresh.Action.RUN, DeferredRefresh.decide(pending, "req-1", REQUESTED.minusSeconds(1800)),
                "the refresh that opened this window started before the request");
    }

    @Test
    void aRequestThatWasCancelledIsIgnored() {
        assertEquals(DeferredRefresh.Action.IGNORE, DeferredRefresh.decide(null, "req-1", null));
    }

    @Test
    void aJobOfAnOlderRequestIsIgnored() {
        assertEquals(DeferredRefresh.Action.IGNORE, DeferredRefresh.decide(pending, "req-0", null), "replaced by a newer request");
        assertEquals(DeferredRefresh.Action.IGNORE, DeferredRefresh.decide(pending, null, null));
    }

    @Test
    void aRefreshThatStartedAfterTheRequestMakesItUnnecessary() {
        assertEquals(DeferredRefresh.Action.SKIP_REDUNDANT, DeferredRefresh.decide(pending, "req-1", REQUESTED.plusSeconds(1)));
        assertEquals(DeferredRefresh.Action.SKIP_REDUNDANT, DeferredRefresh.decide(pending, "req-1", DUE.minusSeconds(60)));
    }

    @Test
    void aRefreshAtTheSameMomentAsTheRequestDoesNotCountAsAfterIt() {
        assertEquals(DeferredRefresh.Action.RUN, DeferredRefresh.decide(pending, "req-1", REQUESTED));
    }

    @Test
    void aRequestThatDidNotRunIsOverdueAfterTenMinutes() {
        assertFalse(DeferredRefresh.overdue(pending, DUE.plus(Duration.ofMinutes(9))));
        assertTrue(DeferredRefresh.overdue(pending, DUE.plus(Duration.ofMinutes(11))));
        assertFalse(DeferredRefresh.overdue(null, DUE.plus(Duration.ofDays(1))));
    }
}
