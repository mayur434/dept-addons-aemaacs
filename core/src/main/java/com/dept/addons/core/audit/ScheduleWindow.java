package com.dept.addons.core.audit;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * When a scheduled audit may start on this environment: between two hours of the day in one time zone. It keeps scheduled
 * runs away from the busy hours of the instance. "Run now" is not bound by it.
 */
public final class ScheduleWindow {

    public static final String DEFAULT_ZONE = "Asia/Kolkata";
    public static final Duration SOONEST = Duration.ofMinutes(2);
    public static final int DAYS_AHEAD = 30;

    /** Night hours only: used whenever a configuration is missing or unusable. */
    public static final ScheduleWindow STRICTEST = new ScheduleWindow(ZoneId.of(DEFAULT_ZONE), 0, 9);

    private final ZoneId zone;
    private final int fromHour;
    private final int untilHour;

    private ScheduleWindow(ZoneId zone, int fromHour, int untilHour) {
        this.zone = zone;
        this.fromHour = fromHour;
        this.untilHour = untilHour;
    }

    public static boolean isUsable(int fromHour, int untilHour) {
        return fromHour >= 0 && untilHour <= 24 && fromHour < untilHour;
    }

    /** An unusable time zone becomes the default one; unusable hours become the night hours. */
    public static ScheduleWindow of(String zoneId, int fromHour, int untilHour) {
        ZoneId zone;
        try {
            zone = ZoneId.of(zoneId == null ? DEFAULT_ZONE : zoneId.trim());
        } catch (DateTimeException e) {
            zone = ZoneId.of(DEFAULT_ZONE);
        }
        return isUsable(fromHour, untilHour) ? new ScheduleWindow(zone, fromHour, untilHour)
                : new ScheduleWindow(zone, STRICTEST.fromHour, STRICTEST.untilHour);
    }

    public ZoneId getZone() {
        return zone;
    }

    public boolean isAllDay() {
        return fromHour == 0 && untilHour == 24;
    }

    public boolean allows(Instant when) {
        int hour = when.atZone(zone).getHour();
        return hour >= fromHour && hour < untilHour;
    }

    /** The moment that date and time of day name in this time zone. */
    public Instant at(LocalDate date, LocalTime time) {
        return ZonedDateTime.of(date, time, zone).toInstant();
    }

    /** Why a run cannot be scheduled for that moment, in words for people; null when it can. */
    public String problem(Instant when, Instant now) {
        if (when.isBefore(now.plus(SOONEST))) {
            return "Choose a time at least " + SOONEST.toMinutes() + " minutes from now.";
        }
        if (when.isAfter(now.plus(Duration.ofDays(DAYS_AHEAD)))) {
            return "Choose a time within the next " + DAYS_AHEAD + " days.";
        }
        if (!allows(when)) {
            return "On this environment a scheduled audit can start only " + describe() + ".";
        }
        return null;
    }

    /** The short name of the time zone, such as IST. */
    public String zoneName() {
        return DateTimeFormatter.ofPattern("z", Locale.ENGLISH).format(Instant.now().atZone(zone));
    }

    /** "between 00:00 and 09:00 IST", or "at any time (IST)". */
    public String describe() {
        if (isAllDay()) {
            return "at any time (" + zoneName() + ")";
        }
        return String.format(Locale.ENGLISH, "between %02d:00 and %02d:00 %s", Integer.valueOf(fromHour), Integer.valueOf(untilHour),
                zoneName());
    }

    /** A moment for people, in this time zone. */
    public String format(Instant when) {
        return DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", Locale.ENGLISH).format(when.atZone(zone)) + " " + zoneName();
    }
}
