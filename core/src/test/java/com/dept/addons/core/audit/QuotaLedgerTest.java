package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class QuotaLedgerTest {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final RunCap PRODUCTION = RunCap.of(1, 72);
    private static final RunCap STAGE = RunCap.of(5, 24);

    private static String[] runs(Duration... ago) {
        String[] out = new String[ago.length];
        for (int i = 0; i < ago.length; i++) {
            out[i] = "run" + i + "@" + NOW.minus(ago[i]).toEpochMilli();
        }
        return out;
    }

    @Test
    void theFirstRunStartsAndIsCounted() {
        QuotaLedger.Decision d = QuotaLedger.enter(null, PRODUCTION, NOW, "a");
        assertTrue(d.allowed);
        assertEquals(1, d.entries.size());
        assertEquals(0, d.runsLeft);
        assertEquals(NOW.plus(Duration.ofHours(72)), d.nextAllowedAt);
    }

    @Test
    void productionAllowsTheNextRunOnlyAfterTheWholeWindow() {
        QuotaLedger.Decision early = QuotaLedger.enter(runs(Duration.ofHours(72).minusMillis(1)), PRODUCTION, NOW, "b");
        assertFalse(early.allowed);
        assertEquals(NOW.plusMillis(1), early.nextAllowedAt);
        assertTrue(QuotaLedger.enter(runs(Duration.ofHours(72)), PRODUCTION, NOW, "b").allowed);
    }

    @Test
    void stageAllowsExactlyFiveInADay() {
        Duration h = Duration.ofHours(1);
        assertTrue(QuotaLedger.enter(runs(h, h, h, h), STAGE, NOW, "fifth").allowed);
        assertFalse(QuotaLedger.enter(runs(h, h, h, h, h), STAGE, NOW, "sixth").allowed);
    }

    @Test
    void theWindowRollsSoTheOldestRunFreesTheNextPlace() {
        QuotaLedger.Decision d = QuotaLedger.peek(runs(Duration.ofHours(23), Duration.ofHours(5), Duration.ofHours(4),
                Duration.ofHours(3), Duration.ofHours(2)), STAGE, NOW);
        assertFalse(d.allowed);
        assertEquals(NOW.plus(Duration.ofHours(1)), d.nextAllowedAt);
    }

    @Test
    void aRepeatedJobIsNotCountedAgain() {
        QuotaLedger.Decision d = QuotaLedger.enter(runs(Duration.ofHours(1)), PRODUCTION, NOW, "run0");
        assertTrue(d.allowed);
        assertEquals(1, d.entries.size());
    }

    @Test
    void peekingAddsNothing() {
        QuotaLedger.Decision d = QuotaLedger.peek(new String[0], STAGE, NOW);
        assertTrue(d.allowed);
        assertEquals(5, d.runsLeft);
        assertNull(d.nextAllowedAt);
        assertTrue(d.entries.isEmpty());
    }

    @Test
    void aClockSetBackDoesNotLockForTheWholeDifference() {
        String[] future = {"x@" + NOW.plus(Duration.ofDays(30)).toEpochMilli()};
        assertEquals(NOW.plus(Duration.ofHours(72)), QuotaLedger.peek(future, PRODUCTION, NOW).nextAllowedAt);
    }

    @Test
    void entriesThatCannotBeDatedAreDropped() {
        assertTrue(QuotaLedger.enter(new String[] {"junk", "@5", "a@soon", null}, PRODUCTION, NOW, "b").allowed);
    }

    @Test
    void anUnusableLimitBecomesTheStrictestOne() {
        int[][] bad = {{0, 24}, {-1, 24}, {25, 24}, {5, 0}, {5, 721}};
        for (int[] pair : bad) {
            RunCap cap = RunCap.of(pair[0], pair[1]);
            assertEquals(1, cap.maxRuns);
            assertEquals(72, cap.windowHours);
        }
        assertEquals(24, RunCap.of(24, 720).maxRuns);
    }

    @Test
    void theLimitReadsAsASentence() {
        assertEquals("1 run in 3 days", PRODUCTION.describe());
        assertEquals("5 runs in 24 hours", STAGE.describe());
        assertEquals("2 runs in 1 hour", RunCap.of(2, 1).describe());
    }
}
