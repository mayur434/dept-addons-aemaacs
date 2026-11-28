package com.dept.addons.core.inventory.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Instant;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class ManualRefreshStateTest {

    private final AemContext context = new AemContext();
    private static final Instant T1 = Instant.parse("2026-11-28T09:00:00Z");
    private static final Instant T2 = Instant.parse("2026-11-28T09:30:00Z");

    @Test
    void thereIsNothingBeforeTheFirstRefresh() {
        assertNull(ManualRefreshState.read(context.resourceResolver()));
    }

    @Test
    void theTimeAndThePersonAreRemembered() throws Exception {
        ManualRefreshState.write(context.resourceResolver(), T1, "admin");
        ManualRefreshState.Marker m = ManualRefreshState.read(context.resourceResolver());
        assertNotNull(m);
        assertEquals(T1, m.at);
        assertEquals("admin", m.by);
    }

    @Test
    void aLaterRefreshReplacesTheEarlierRecord() throws Exception {
        ManualRefreshState.write(context.resourceResolver(), T1, "admin");
        ManualRefreshState.write(context.resourceResolver(), T2, "maria");
        ManualRefreshState.Marker m = ManualRefreshState.read(context.resourceResolver());
        assertEquals(T2, m.at);
        assertEquals("maria", m.by);
    }

    @Test
    void whenNothingWasQueuedThePreviousRecordComesBack() throws Exception {
        ManualRefreshState.write(context.resourceResolver(), T1, "admin");
        ManualRefreshState.Marker before = ManualRefreshState.read(context.resourceResolver());
        ManualRefreshState.write(context.resourceResolver(), T2, "maria");
        ManualRefreshState.restore(context.resourceResolver(), before);
        ManualRefreshState.Marker m = ManualRefreshState.read(context.resourceResolver());
        assertEquals(T1, m.at);
        assertEquals("admin", m.by);
    }

    @Test
    void whenThereWasNoPreviousRecordRestoringRemovesIt() throws Exception {
        ManualRefreshState.write(context.resourceResolver(), T2, "maria");
        ManualRefreshState.restore(context.resourceResolver(), null);
        assertNull(ManualRefreshState.read(context.resourceResolver()));
    }

    private static final Instant RUN_AT = Instant.parse("2026-11-28T12:00:05Z");

    private ManualRefreshState.Pending pending() {
        return new ManualRefreshState.Pending("req-1", "admin", T1, RUN_AT);
    }

    @Test
    void aWaitingRefreshIsRemembered() throws Exception {
        ManualRefreshState.setPending(context.resourceResolver(), pending());
        ManualRefreshState.Pending p = ManualRefreshState.pending(context.resourceResolver());
        assertNotNull(p);
        assertEquals("req-1", p.id);
        assertEquals("admin", p.by);
        assertEquals(T1, p.requestedAt);
        assertEquals(RUN_AT, p.runAt);
        assertNull(ManualRefreshState.read(context.resourceResolver()), "waiting is not the same as having refreshed");
    }

    @Test
    void cancellingLeavesTheOutcomeAndNoRequest() throws Exception {
        ManualRefreshState.setPending(context.resourceResolver(), pending());
        ManualRefreshState.finish(context.resourceResolver(), ManualRefreshState.Outcome.of("cancelled", T2));
        ManualRefreshState.Snapshot s = ManualRefreshState.snapshot(context.resourceResolver());
        assertNull(s.pending);
        assertEquals("cancelled", s.outcome.kind);
        assertEquals(T2, s.outcome.at);
    }

    @Test
    void aNewRequestForgetsWhatHappenedToTheOneBefore() throws Exception {
        ManualRefreshState.setPending(context.resourceResolver(), pending());
        ManualRefreshState.finish(context.resourceResolver(), ManualRefreshState.Outcome.of("cancelled", T2));
        ManualRefreshState.setPending(context.resourceResolver(), pending());
        assertNull(ManualRefreshState.snapshot(context.resourceResolver()).outcome);
        assertNotNull(ManualRefreshState.pending(context.resourceResolver()));
    }

    @Test
    void aSkippedRequestRemembersWhichRefreshCoveredIt() throws Exception {
        ManualRefreshState.setPending(context.resourceResolver(), pending());
        ManualRefreshState.finish(context.resourceResolver(), new ManualRefreshState.Outcome("skipped", T2, T1, "schedule", null));
        ManualRefreshState.Outcome o = ManualRefreshState.snapshot(context.resourceResolver()).outcome;
        assertEquals("skipped", o.kind);
        assertEquals(T1, o.refreshAt);
        assertEquals("schedule", o.refreshTrigger);
    }

    @Test
    void startingAWaitingRefreshCountsAsTheManualRefreshOfTheWindow() throws Exception {
        ManualRefreshState.write(context.resourceResolver(), T1, "earlier");
        ManualRefreshState.setPending(context.resourceResolver(), pending());
        ManualRefreshState.startWaiting(context.resourceResolver(), RUN_AT, "admin");
        ManualRefreshState.Snapshot s = ManualRefreshState.snapshot(context.resourceResolver());
        assertEquals(RUN_AT, s.marker.at, "the window starts again from here");
        assertEquals("admin", s.marker.by);
        assertNull(s.pending);
        assertEquals("ran", s.outcome.kind);
    }

    @Test
    void anIncompleteRequestIsNoRequest() throws Exception {
        ManualRefreshState.setPending(context.resourceResolver(), pending());
        ModifiableValueMap map = context.resourceResolver().getResource(ManualRefreshState.PATH).adaptTo(ModifiableValueMap.class);
        map.remove("deferredRunAt");
        context.resourceResolver().commit();
        assertNull(ManualRefreshState.pending(context.resourceResolver()));
    }

    @Test
    void finishingWhenNothingIsStoredStoresNothing() throws Exception {
        ManualRefreshState.finish(context.resourceResolver(), null);
        assertNull(context.resourceResolver().getResource(ManualRefreshState.PATH), "no empty record is created");
    }

    @Test
    void anUnreadableTimeIsTreatedAsNoRecordNotAsAnError() throws Exception {
        ManualRefreshState.write(context.resourceResolver(), T1, "admin");
        ModifiableValueMap map = context.resourceResolver().getResource(ManualRefreshState.PATH).adaptTo(ModifiableValueMap.class);
        map.put("lastManualRefreshAt", "yesterday afternoon");
        context.resourceResolver().commit();
        assertNull(ManualRefreshState.read(context.resourceResolver()));
    }
}
