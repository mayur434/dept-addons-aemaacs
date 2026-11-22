package com.dept.addons.core.inventory.cron;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class ScheduleCheckTest {

    private static final Instant NOW = Instant.parse("2026-11-22T10:17:33Z");
    private static final Duration HOUR = Duration.ofHours(1);

    @Test
    void nightlyShowsTheNextThreeRunsInTheGivenZone() {
        ScheduleCheck c = ScheduleCheck.check("0 0 2 * * ?", ZoneOffset.UTC, NOW, HOUR, 3);
        assertTrue(c.isValid());
        assertEquals(3, c.nextRuns().size());
        assertEquals("2026-11-23T02:00Z", c.nextRuns().get(0).toLocalDateTime().toString() + "Z");
        assertEquals("2026-11-25T02:00Z", c.nextRuns().get(2).toLocalDateTime().toString() + "Z");
    }

    @Test
    void sameExpressionInAnotherZoneIsAnotherInstant() {
        ScheduleCheck utc = ScheduleCheck.check("0 0 2 * * ?", ZoneOffset.UTC, NOW, HOUR, 1);
        ScheduleCheck ny = ScheduleCheck.check("0 0 2 * * ?", ZoneId.of("America/New_York"), NOW, HOUR, 1);
        assertFalse(utc.nextRuns().get(0).toInstant().equals(ny.nextRuns().get(0).toInstant()));
    }

    @Test
    void everyMinuteIsRefusedBecauseOfTheMinimumInterval() {
        ScheduleCheck c = ScheduleCheck.check("0 * * * * ?", ZoneOffset.UTC, NOW, HOUR, 3);
        assertFalse(c.isValid());
        assertTrue(c.errors().get(0).contains("Runs too often"), c.errors().get(0));
        assertTrue(c.nextRuns().isEmpty());
    }

    @Test
    void twoRunsCloseTogetherAreRefusedEvenWhenTheRestIsSparse() {
        assertFalse(ScheduleCheck.check("0 0,30 2 * * ?", ZoneOffset.UTC, NOW, HOUR, 3).isValid());
        assertTrue(ScheduleCheck.check("0 0 2,3 * * ?", ZoneOffset.UTC, NOW, HOUR, 3).isValid());
    }

    @Test
    void hourlyIsTheSmallestAcceptedInterval() {
        assertTrue(ScheduleCheck.check("0 0 * * * ?", ZoneOffset.UTC, NOW, HOUR, 3).isValid());
        assertFalse(ScheduleCheck.check("0 0/59 * * * ?", ZoneOffset.UTC, NOW, HOUR, 3).isValid());
    }

    @Test
    void anExpressionThatNeverFiresIsRefused() {
        ScheduleCheck c = ScheduleCheck.check("0 0 0 1 1 ? 2020", ZoneOffset.UTC, NOW, HOUR, 3);
        assertFalse(c.isValid());
        assertEquals("The expression never fires in the future", c.errors().get(0));
    }

    @Test
    void syntaxErrorsAreExplained() {
        assertFalse(ScheduleCheck.check("not a cron", ZoneOffset.UTC, NOW, HOUR, 3).isValid());
        assertFalse(ScheduleCheck.check("0 0 2 * * *", ZoneOffset.UTC, NOW, HOUR, 3).isValid()); // both day fields set
        assertFalse(ScheduleCheck.check("", ZoneOffset.UTC, NOW, HOUR, 3).isValid());
        assertFalse(ScheduleCheck.check(null, ZoneOffset.UTC, NOW, HOUR, 3).isValid());
    }
}
