package com.dept.addons.core.inventory.cron;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What the Setup console shows for a refresh schedule: whether the expression is acceptable and when it runs next.
 * The structure is validated by {@link CronExpression}; this class adds the product rule that a refresh may not run
 * more often than the configured minimum interval, because every refresh walks the repository and may replicate.
 * Sling validates the expression again when the job is scheduled, and that result stays authoritative.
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
        CronExpression expr;
        try {
            expr = CronExpression.parse(cron);
        } catch (CronParseException e) {
            errors.add(e.getMessage());
            return new ScheduleCheck(errors, new ArrayList<ZonedDateTime>());
        }
        List<ZonedDateTime> window = expr.nextFireTimes(ZonedDateTime.ofInstant(now, zone), Math.max(WINDOW, previewCount));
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
        List<ZonedDateTime> next = new ArrayList<ZonedDateTime>(window.subList(0, Math.min(previewCount, window.size())));
        return new ScheduleCheck(errors, next);
    }
}
