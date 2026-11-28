package com.dept.addons.core.inventory.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ManualRefreshGuardTest {

    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final Duration THREE_HOURS = Duration.ofMinutes(180);

    @Test
    void theSettingMeansMinutes() {
        assertEquals(180, ManualRefreshGuard.parseMinutes("180"));
        assertEquals(60, ManualRefreshGuard.parseMinutes(" 60 "));
        assertEquals(0, ManualRefreshGuard.parseMinutes("0"), "zero is the explicit way to say no limit (local development)");
    }

    @Test
    void anUnusableSettingNeverSwitchesTheGuardOff() {
        assertEquals(180, ManualRefreshGuard.parseMinutes(null));
        assertEquals(180, ManualRefreshGuard.parseMinutes(""));
        assertEquals(180, ManualRefreshGuard.parseMinutes("   "));
        assertEquals(180, ManualRefreshGuard.parseMinutes("three hours"));
        assertEquals(180, ManualRefreshGuard.parseMinutes("$[env:DEPT_LIBRARY_MANUAL_REFRESH_MINUTES;default=180]"), "a placeholder the platform did not fill in");
        assertEquals(180, ManualRefreshGuard.parseMinutes("-5"));
        assertEquals(180, ManualRefreshGuard.parseMinutes("1.5"));
    }

    @Test
    void aSettingLongerThanAWeekIsCutToAWeek() {
        assertEquals(ManualRefreshGuard.MAX_MINUTES, ManualRefreshGuard.parseMinutes("99999999"));
        assertEquals(10080, ManualRefreshGuard.MAX_MINUTES);
        assertEquals(180, ManualRefreshGuard.parseMinutes("99999999999999999999"), "too large to be a number at all: unreadable, so the default");
    }

    @Test
    void theFirstRefreshIsAllowed() {
        ManualRefreshGuard.Decision d = ManualRefreshGuard.decide(NOW, null, THREE_HOURS);
        assertTrue(d.allowed);
        assertNull(d.nextAllowedAt);
    }

    @Test
    void aSecondOneInsideTheWindowIsRefusedAndSaysWhenItIsPossible() {
        ManualRefreshGuard.Decision d = ManualRefreshGuard.decide(NOW, NOW.minus(Duration.ofMinutes(10)), THREE_HOURS);
        assertFalse(d.allowed);
        assertEquals(NOW.minus(Duration.ofMinutes(10)).plus(THREE_HOURS), d.nextAllowedAt);
        assertEquals(170 * 60L, d.retryAfterSeconds);
    }

    @Test
    void theBoundaryIsExact() {
        assertFalse(ManualRefreshGuard.decide(NOW, NOW.minus(THREE_HOURS).plusSeconds(1), THREE_HOURS).allowed, "one second early");
        assertTrue(ManualRefreshGuard.decide(NOW, NOW.minus(THREE_HOURS), THREE_HOURS).allowed, "exactly three hours");
        assertTrue(ManualRefreshGuard.decide(NOW, NOW.minus(THREE_HOURS).minusSeconds(1), THREE_HOURS).allowed, "a second late");
    }

    @Test
    void aPartOfASecondCountsAsAWholeSecondToWait() {
        ManualRefreshGuard.Decision d = ManualRefreshGuard.decide(NOW.plusMillis(500), NOW.minus(THREE_HOURS).plusSeconds(1), THREE_HOURS);
        assertFalse(d.allowed);
        assertEquals(1L, d.retryAfterSeconds);
    }

    @Test
    void aZeroIntervalMeansNoLimit() {
        assertTrue(ManualRefreshGuard.decide(NOW, NOW, Duration.ZERO).allowed);
        assertTrue(ManualRefreshGuard.decide(NOW, NOW, Duration.ofMinutes(-1)).allowed);
    }

    @Test
    void aClockSetBackDoesNotLockTheButtonForTheDifference() {
        ManualRefreshGuard.Decision d = ManualRefreshGuard.decide(NOW, NOW.plus(Duration.ofDays(2)), THREE_HOURS);
        assertFalse(d.allowed, "still inside the window, counted from now");
        assertEquals(NOW.plus(THREE_HOURS), d.nextAllowedAt, "not two days and three hours");
    }

    @Test
    void waitsAreWrittenForPeople() {
        assertEquals("less than a minute", ManualRefreshGuard.describe(Duration.ofSeconds(20)));
        assertEquals("1 min", ManualRefreshGuard.describe(Duration.ofSeconds(60)));
        assertEquals("2 min", ManualRefreshGuard.describe(Duration.ofSeconds(61)), "a part of a minute rounds up: never promise earlier than it is");
        assertEquals("45 min", ManualRefreshGuard.describe(Duration.ofMinutes(45)));
        assertEquals("3 h", ManualRefreshGuard.describe(Duration.ofMinutes(180)));
        assertEquals("2 h 52 min", ManualRefreshGuard.describe(Duration.ofMinutes(172)));
        assertEquals("less than a minute", ManualRefreshGuard.describe(Duration.ofSeconds(-5)));
    }

    @Test
    void theIntervalIsWrittenForPeople() {
        assertEquals("3 hours", ManualRefreshGuard.interval(180));
        assertEquals("1 hour", ManualRefreshGuard.interval(60));
        assertEquals("90 minutes", ManualRefreshGuard.interval(90));
        assertEquals("1 minute", ManualRefreshGuard.interval(1));
        assertEquals("5 minutes", ManualRefreshGuard.interval(5));
    }
}
