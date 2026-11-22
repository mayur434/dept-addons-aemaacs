package com.dept.addons.core.inventory.cron;

import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;
import org.quartz.CronExpression;

/**
 * What the Setup console shows for a refresh schedule: whether the expression is acceptable and when it runs next.
 *
 * <p>The expression is read by Quartz's own {@link CronExpression}, the class Sling scheduled jobs use, so what the console
 * previews is what the scheduler will do, including time zone and daylight saving behaviour. (Quartz is not exported by
 * either AEM platform; the class is unpacked into this bundle at build time, see {@code core/pom.xml}.) This class adds
 * the product rule that a refresh may not run more often than the minimum interval, because every refresh walks the
 * repository and may replicate.
 */
public final class ScheduleCheck {

    /** Fire times examined for the minimum-interval rule. */
    static final int WINDOW = 120;

    private final List<String> errors;
    private final List<ZonedDateTime> nextRuns;

    private ScheduleCheck(List<String> errors, List<ZonedDateTime> nextRuns) {
        this.errors = Collections.unmodifiableList(errors);
        this.nextRuns = Collections.unmodifiableList(nextRuns);
    }

    public boolean isValid() {
        return errors.isEmpty();
    }

    /** Messages for the person editing the expression; empty when valid. */
    public List<String> errors() {
        return errors;
    }

    /** The next runs (at most {@code previewCount}), in the given zone; empty when invalid. */
    public List<ZonedDateTime> nextRuns() {
        return nextRuns;
    }

    public static ScheduleCheck check(String cron, ZoneId zone, Instant now, Duration minInterval, int previewCount) {
        List<String> errors = new ArrayList<String>();
        if (cron == null || cron.trim().isEmpty()) {
            errors.add("The expression is empty");
            return new ScheduleCheck(errors, new ArrayList<ZonedDateTime>());
        }
        CronExpression expr;
        try {
            expr = new CronExpression(cron.trim());
        } catch (ParseException e) {
            errors.add(e.getMessage());
            return new ScheduleCheck(errors, new ArrayList<ZonedDateTime>());
        }
        expr.setTimeZone(TimeZone.getTimeZone(zone));
        List<ZonedDateTime> window = new ArrayList<ZonedDateTime>();
        Date cursor = Date.from(now);
        for (int i = 0; i < Math.max(WINDOW, previewCount); i++) {
            Date next = expr.getNextValidTimeAfter(cursor);
            if (next == null) {
                break;
            }
            window.add(ZonedDateTime.ofInstant(next.toInstant(), zone));
            cursor = next;
        }
        if (window.isEmpty()) {
            errors.add("The expression never fires in the future");
            return new ScheduleCheck(errors, new ArrayList<ZonedDateTime>());
        }
        for (int i = 1; i < window.size(); i++) {
            Duration gap = Duration.between(window.get(i - 1), window.get(i));
            if (gap.compareTo(minInterval) < 0) {
                errors.add("Runs too often: " + window.get(i - 1).toLocalDateTime() + " and " + window.get(i).toLocalDateTime()
                        + " are " + gap.getSeconds() + " s apart, the minimum interval is " + minInterval.toMinutes() + " min");
                return new ScheduleCheck(errors, new ArrayList<ZonedDateTime>());
            }
        }
        return new ScheduleCheck(errors, new ArrayList<ZonedDateTime>(window.subList(0, Math.min(previewCount, window.size()))));
    }
}
