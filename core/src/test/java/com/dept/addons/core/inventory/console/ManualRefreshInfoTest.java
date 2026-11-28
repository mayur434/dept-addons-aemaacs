package com.dept.addons.core.inventory.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ManualRefreshInfoTest {

    private static final ZoneId ZONE = ZoneId.of("UTC");
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");

    private static ManualRefreshInfo info(Instant lastManual, Instant lastRefresh, String trigger, String by, Instant nextScheduled) {
        ManualRefreshGuard.Decision d = ManualRefreshGuard.decide(NOW, lastManual, Duration.ofMinutes(180));
        return new ManualRefreshInfo(180, NOW, d, lastManual, by, lastRefresh, trigger, by, nextScheduled);
    }

    @Test
    void whenItIsAvailableItSaysOnlyThat() {
        String m = info(null, null, null, null, null).message(ZONE);
        assertEquals("Refresh now is available. It can be used once every 3 hours, to protect the performance of this server.", m);
    }

    @Test
    void whenItIsRefusedItSaysWhatTheLibraryAlreadyHoldsAndWhenNewChangesAppear() {
        Instant manual = NOW.minus(Duration.ofMinutes(8));
        String m = info(manual, manual, "manual", "admin", Instant.parse("2026-11-29T02:30:00Z")).message(ZONE);
        assertTrue(m.contains("The library was refreshed recently (by admin at 28 Nov 09:52), so it already has every change made before then."), m);
        assertTrue(m.contains("once every 3 hours, to protect the performance of this server."), m);
        assertTrue(m.contains("available again at 28 Nov 12:52 (in 2 h 52 min)"), m);
        assertTrue(m.contains("the automatic refresh at 29 Nov 02:30 if you do not use it"), m);
        assertTrue(m.contains("Times are in the server's time zone (UTC)."), m);
    }

    @Test
    void anAutomaticRefreshThatComesBeforeTheButtonUnlocksIsNamedFirst() {
        Instant manual = NOW.minus(Duration.ofMinutes(8));
        String m = info(manual, manual, "manual", "admin", NOW.plus(Duration.ofMinutes(50))).message(ZONE);
        assertTrue(m.contains("will appear in the next automatic refresh at 28 Nov 10:50 (in 50 min)"), m);
        assertTrue(m.contains("Refresh now is available again at 28 Nov 12:52"), m);
    }

    @Test
    void withTheScheduleOffItSaysSo() {
        Instant manual = NOW.minus(Duration.ofMinutes(8));
        String m = info(manual, manual, "manual", "admin", null).message(ZONE);
        assertTrue(m.contains("The automatic refresh is off, so nothing refreshes by itself before then."), m);
    }

    @Test
    void anAutomaticRefreshIsNamedAsSuch() {
        Instant manual = NOW.minus(Duration.ofMinutes(8));
        Instant automatic = NOW.minus(Duration.ofMinutes(3));
        String m = info(manual, automatic, "schedule", "", null).message(ZONE);
        assertTrue(m.contains("refreshed recently (automatically at 28 Nov 09:57)"), m);
    }

    @Test
    void withNoRunInTheHistoryItDoesNotClaimTheLibraryIsCurrent() {
        Instant manual = NOW.minus(Duration.ofMinutes(8));
        String m = info(manual, null, null, null, null).message(ZONE);
        assertFalse(m.contains("refreshed recently"), m);
        assertTrue(m.startsWith("Refresh now can be used once every 3 hours"), m);
    }

    @Test
    void theJsonCarriesWhatTheConsoleNeeds() {
        Instant manual = NOW.minus(Duration.ofMinutes(8));
        Map<String, Object> j = info(manual, manual, "manual", "admin", Instant.parse("2026-11-29T02:30:00Z")).toJson(ZONE);
        assertEquals(180, j.get("minIntervalMinutes"));
        assertEquals(Boolean.TRUE, j.get("limited"));
        assertEquals(Boolean.FALSE, j.get("allowedNow"));
        assertEquals("2026-11-28T12:52:00Z", j.get("nextAllowedAt"));
        assertEquals(172L * 60, j.get("retryAfterSeconds"));
        assertEquals("2026-11-29T02:30:00Z", j.get("nextScheduledAt"));
        assertEquals("UTC", j.get("serverZone"));
        @SuppressWarnings("unchecked")
        Map<String, Object> lastRefresh = (Map<String, Object>) j.get("lastRefresh");
        assertEquals("manual", lastRefresh.get("trigger"));
        assertEquals("admin", lastRefresh.get("by"));
        assertEquals("2026-11-28T09:52:00Z", lastRefresh.get("at"));
    }

    @Test
    void whenAllowedTheJsonHasNoUnlockTime() {
        Map<String, Object> j = info(null, null, null, null, null).toJson(ZONE);
        assertEquals(Boolean.TRUE, j.get("allowedNow"));
        assertNull(j.get("nextAllowedAt"));
        assertFalse(j.containsKey("lastRefresh"));
        assertFalse(j.containsKey("lastManual"));
    }

    private static ManualRefreshInfo withWaiting(String by, Instant nextScheduled, ManualRefreshState.Outcome outcome) {
        Instant manual = NOW.minus(Duration.ofMinutes(8));
        ManualRefreshGuard.Decision d = ManualRefreshGuard.decide(NOW, manual, Duration.ofMinutes(180));
        ManualRefreshState.Pending p = by == null ? null
                : new ManualRefreshState.Pending("req-1", by, NOW.minus(Duration.ofMinutes(2)), d.nextAllowedAt.plusSeconds(5));
        return new ManualRefreshInfo(180, NOW, d, manual, "admin", manual, "manual", "admin", nextScheduled, p, outcome);
    }

    @Test
    void aRefusalSaysWhenARefreshIsAlreadyWaiting() {
        String m = withWaiting("maria", null, null).message(ZONE);
        assertTrue(m.contains("A refresh asked for by maria is already waiting and will start by itself at 28 Nov 12:52 (in 2 h 52 min), unless a refresh runs before then."), m);
    }

    @Test
    void theWaitingRefreshIsInTheJsonForTheConsole() {
        Map<String, Object> j = withWaiting("maria", null, null).toJson(ZONE);
        @SuppressWarnings("unchecked")
        Map<String, Object> d = (Map<String, Object>) j.get("deferred");
        assertEquals(Boolean.TRUE, d.get("pending"));
        assertEquals("maria", d.get("by"));
        assertEquals("2026-11-28T09:58:00Z", d.get("requestedAt"));
        assertEquals("2026-11-28T12:52:05Z", d.get("runAt"));
        assertEquals(Boolean.FALSE, d.get("overdue"));
    }

    @Test
    void nothingWaitingMeansNoDeferredEntry() {
        Map<String, Object> j = withWaiting(null, null, null).toJson(ZONE);
        assertFalse(j.containsKey("deferred"));
        assertFalse(j.containsKey("lastDeferred"));
        assertFalse(withWaiting(null, null, null).message(ZONE).contains("already waiting"));
    }

    @Test
    void whatHappenedToTheLastWaitingRefreshIsInTheJson() {
        Instant covered = NOW.minus(Duration.ofMinutes(30));
        Map<String, Object> j = withWaiting(null, null, new ManualRefreshState.Outcome("skipped", NOW, covered, "schedule", null)).toJson(ZONE);
        @SuppressWarnings("unchecked")
        Map<String, Object> o = (Map<String, Object>) j.get("lastDeferred");
        assertEquals("skipped", o.get("kind"));
        assertEquals(covered.toString(), o.get("refreshAt"));
        assertEquals("schedule", o.get("refreshTrigger"));
        assertFalse(o.containsKey("reason"));
        Map<String, Object> f = (Map<String, Object>) withWaiting(null, null, new ManualRefreshState.Outcome("failed", NOW, null, null, "the refresh could not be queued")).toJson(ZONE).get("lastDeferred");
        assertEquals("the refresh could not be queued", f.get("reason"));
    }

    @Test
    void aRefreshThatStartedByItselfIsDescribedAsSuch() {
        Instant started = NOW.minus(Duration.ofMinutes(3));
        ManualRefreshGuard.Decision d = ManualRefreshGuard.decide(NOW, started, Duration.ofMinutes(180));
        String m = new ManualRefreshInfo(180, NOW, d, started, "maria", started, "deferred", "maria", null).message(ZONE);
        assertTrue(m.contains("refreshed recently (for maria, as asked, when it was due at 28 Nov 09:57)"), m);
    }

    @Test
    void noLimitIsReportedAsSuchAndAlwaysAllowed() {
        ManualRefreshInfo i = new ManualRefreshInfo(0, NOW, ManualRefreshGuard.decide(NOW, NOW, Duration.ZERO), NOW, "admin", NOW, "manual", "admin", null);
        assertEquals("Refresh now is available.", i.message(ZONE));
        assertEquals(Boolean.FALSE, i.toJson(ZONE).get("limited"));
        assertEquals(Boolean.TRUE, i.toJson(ZONE).get("allowedNow"));
    }
}
