package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class ScheduleWindowTest {

    private static final ScheduleWindow NIGHT = ScheduleWindow.of("Asia/Kolkata", 0, 9);
    private static final LocalDate DAY = LocalDate.of(2026, 12, 2);
    /** 1 December 2026, 12:00 in India. */
    private static final Instant NOW = Instant.parse("2026-12-01T06:30:00Z");

    private static Instant indian(int hour, int minute) {
        return NIGHT.at(DAY, LocalTime.of(hour, minute));
    }

    @Test
    void theNightWindowRunsFromMidnightUpToNineInIndia() {
        assertEquals(Instant.parse("2026-12-01T18:30:00Z"), indian(0, 0));
        assertTrue(NIGHT.allows(indian(0, 0)));
        assertTrue(NIGHT.allows(indian(8, 59)));
        assertFalse(NIGHT.allows(indian(9, 0)));
        assertFalse(NIGHT.allows(indian(23, 59)));
        assertEquals("between 00:00 and 09:00 IST", NIGHT.describe());
    }

    @Test
    void aTimeMustBeAheadWithinAMonthAndInsideTheWindow() {
        assertNull(NIGHT.problem(indian(2, 0), NOW));
        assertTrue(NIGHT.problem(indian(10, 0), NOW).contains("only between"));
        assertTrue(NIGHT.problem(NOW.plusSeconds(60), NOW).contains("at least 2 minutes"));
        assertTrue(NIGHT.problem(NOW.plus(Duration.ofDays(31)), NOW).contains("30 days"));
    }

    @Test
    void anAllDayWindowAllowsAnyHour() {
        ScheduleWindow any = ScheduleWindow.of("Asia/Kolkata", 0, 24);
        assertTrue(any.isAllDay());
        assertTrue(any.allows(indian(13, 0)));
        assertEquals("at any time (IST)", any.describe());
    }

    @Test
    void unusableSettingsBecomeTheStrictOnes() {
        for (int[] bad : new int[][] {{-1, 9}, {9, 9}, {10, 2}, {0, 25}}) {
            assertEquals("between 00:00 and 09:00 IST", ScheduleWindow.of("Asia/Kolkata", bad[0], bad[1]).describe());
        }
        assertEquals("Asia/Kolkata", ScheduleWindow.of("Mars/Olympus", 0, 24).getZone().getId());
        assertEquals("Asia/Kolkata", ScheduleWindow.of(null, 0, 24).getZone().getId());
        assertEquals("Europe/London", ScheduleWindow.of(" Europe/London ", 0, 5).getZone().getId());
    }
}
