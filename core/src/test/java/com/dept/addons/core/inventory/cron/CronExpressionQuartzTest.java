package com.dept.addons.core.inventory.cron;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Random;
import java.util.TimeZone;
import org.junit.jupiter.api.Test;

/**
 * Compares {@link CronExpression} with Quartz itself, which is what Sling scheduled jobs use. A large generated set of
 * expressions (valid and invalid) must be accepted or rejected the same way and, when valid, produce the same next fire
 * times. Quartz is a test dependency only: it is not exported by AEM and is never shipped.
 */
class CronExpressionQuartzTest {

    private static final String[] MONTH_NAMES = {"JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"};
    private static final String[] DAY_NAMES = {"SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"};

    private static final ZonedDateTime[] STARTS = {
        ZonedDateTime.of(2026, 11, 22, 10, 17, 33, 0, ZoneOffset.UTC),
        ZonedDateTime.of(2028, 2, 28, 23, 59, 59, 0, ZoneOffset.UTC),
        ZonedDateTime.of(2027, 12, 31, 0, 0, 0, 0, ZoneOffset.UTC),
        ZonedDateTime.of(2026, 3, 1, 5, 0, 0, 0, ZoneOffset.UTC),
    };

    @Test
    void knownExpressions() throws Exception {
        String[] known = {
            "0 0 2 * * ?", "0 0/30 * * * ?", "0 15 10 ? * MON-FRI", "0 0 12 1/5 * ?", "0 0 0 L * ?", "0 0 0 L-3 * ?",
            "0 0 0 LW * ?", "0 0 0 15W * ?", "0 0 0 ? * 6L", "0 0 0 ? * 6#3", "0 0 0 29 2 ? 2028-2032", "0 0 22-2 * * ?",
            "0 0 0 ? * L", "0 0 8,12,18 ? * SUN", "0 0 0 31 * ?", "0 0 0 1 JAN,JUL ?", "0 30 4 ? 1-3 TUE#2", "0 0 0 ? * *",
        };
        List<String> problems = new ArrayList<String>();
        for (String e : known) {
            compareOne(e, ZoneOffset.UTC, problems);
        }
        assertEquals(new ArrayList<String>(), problems);
    }

    @Test
    void generatedExpressionsAgreeWithQuartzInUtc() throws Exception {
        List<String> problems = new ArrayList<String>();
        Random rnd = new Random(20261122L);
        int valid = 0;
        for (int i = 0; i < 25000; i++) {
            String e = generate(rnd);
            if (compareOne(e, ZoneOffset.UTC, problems)) {
                valid++;
            }
            if (problems.size() > 15) {
                break;
            }
        }
        assertEquals(new ArrayList<String>(), problems, "valid expressions compared: " + valid);
        assertTrue(valid > 5000, "the generator must produce plenty of valid expressions, got " + valid);
    }

    @Test
    void generatedExpressionsAgreeWithQuartzInDaylightSavingZones() throws Exception {
        for (String zoneId : new String[] {"Europe/London", "America/New_York", "Australia/Sydney"}) {
            List<String> problems = new ArrayList<String>();
            Random rnd = new Random(7L);
            for (int i = 0; i < 4000; i++) {
                compareOne(generate(rnd), ZoneId.of(zoneId), problems);
                if (problems.size() > 10) {
                    break;
                }
            }
            assertEquals(new ArrayList<String>(), problems, zoneId);
        }
    }

    /** Returns true when both accept the expression. Adds a message to {@code problems} on any disagreement. */
    private static boolean compareOne(String expr, ZoneId zone, List<String> problems) throws Exception {
        boolean quartzOk = org.quartz.CronExpression.isValidExpression(expr);
        CronExpression ours = null;
        String ourError = null;
        try {
            ours = CronExpression.parse(expr);
        } catch (CronParseException e) {
            ourError = e.getMessage();
        }
        if (quartzOk && ours == null && strictlyRejected(expr, ourError)) {
            return false; // we are deliberately stricter than Quartz here (see strictlyRejected)
        }
        if (quartzOk != (ours != null)) {
            problems.add("validity differs for '" + expr + "': quartz=" + quartzOk + ", ours=" + (ours != null ? "valid" : ourError));
            return false;
        }
        if (!quartzOk) {
            return false;
        }
        org.quartz.CronExpression q = new org.quartz.CronExpression(expr);
        q.setTimeZone(TimeZone.getTimeZone(zone));
        for (ZonedDateTime start : STARTS) {
            ZonedDateTime s = start.withZoneSameInstant(zone);
            List<ZonedDateTime> mine = ours.nextFireTimes(s, 8);
            Date cursor = Date.from(s.toInstant());
            for (int n = 0; n < mine.size(); n++) {
                Date expected = q.getTimeAfter(cursor);
                long got = mine.get(n).toInstant().toEpochMilli();
                if (expected == null || expected.getTime() != got) {
                    problems.add("'" + expr + "' in " + zone + " from " + s + " fire #" + (n + 1) + ": quartz="
                            + (expected == null ? "none" : expected.toInstant()) + ", ours=" + mine.get(n).toInstant());
                    return true;
                }
                cursor = expected;
            }
            if (mine.size() < 8) {
                Date expected = q.getTimeAfter(cursor);
                if (expected != null && expected.toInstant().atZone(ZoneOffset.UTC).getYear() <= CronExpression.MAX_YEAR) {
                    problems.add("'" + expr + "' in " + zone + " from " + s + ": ours stopped after " + mine.size()
                            + " but quartz has " + expected.toInstant());
                    return true;
                }
            }
        }
        return true;
    }

    /**
     * Quartz is looser than its documentation: it reads the value 99 as '*', accepts a step of 0 or one larger than the
     * field, ignores empty list items, ignores a step on a named range and the third part of "1-2-3", and treats 29W to 31W by calendar overflow. We reject those on purpose, so an admin gets an error instead of a surprise.
     * Anything else that Quartz accepts and we reject is a bug.
     */
    private static boolean strictlyRejected(String expr, String ourError) {
        if (ourError == null) {
            return false;
        }
        if (ourError.startsWith("The step") || ourError.startsWith("Empty item") || ourError.startsWith("Empty field")
                || ourError.startsWith("A step cannot be combined with names") || ourError.startsWith("Nearest weekday")) {
            return true;
        }
        if (ourError.startsWith("Not a valid") && expr.matches(".*\\d+-\\d+-\\d+.*")) {
            return true; // Quartz silently drops the third part of "1-2-3"
        }
        return ourError.contains("is outside") && (expr.contains("99") || expr.contains("98"));
    }

    // ---------------------------------------------------------------- generator

    private static String generate(Random r) {
        String sec = field(r, 0, 59, null);
        String min = field(r, 0, 59, null);
        String hour = field(r, 0, 23, null);
        String month = field(r, 1, 12, MONTH_NAMES);
        String dom;
        String dow;
        int mode = r.nextInt(10);
        if (mode < 4) {
            dom = specialDom(r);
            dow = "?";
        } else if (mode < 8) {
            dom = "?";
            dow = specialDow(r);
        } else if (mode == 8) {
            dom = r.nextBoolean() ? "?" : field(r, 1, 31, null);
            dow = "?"; // both '?' or plain
        } else {
            dom = field(r, 1, 31, null);
            dow = field(r, 1, 7, DAY_NAMES); // both specified: Quartz rejects
        }
        StringBuilder b = new StringBuilder();
        b.append(sec).append(' ').append(min).append(' ').append(hour).append(' ').append(dom).append(' ').append(month)
                .append(' ').append(dow);
        if (r.nextInt(6) == 0) {
            int y = 2026 + r.nextInt(8);
            b.append(' ').append(r.nextBoolean() ? String.valueOf(y) : y + "-" + (y + r.nextInt(5)));
        }
        return b.toString();
    }

    private static String specialDom(Random r) {
        switch (r.nextInt(8)) {
            case 0: return "L";
            case 1: return "L-" + (1 + r.nextInt(30));
            case 2: return "LW";
            case 3: return (1 + r.nextInt(31)) + "W";
            default: return field(r, 1, 31, null);
        }
    }

    private static String specialDow(Random r) {
        switch (r.nextInt(8)) {
            case 0: return "L";
            case 1: return (1 + r.nextInt(7)) + "L";
            case 2: return DAY_NAMES[r.nextInt(7)] + "L";
            case 3: return (1 + r.nextInt(7)) + "#" + (1 + r.nextInt(5));
            case 4: return DAY_NAMES[r.nextInt(7)] + "#" + (1 + r.nextInt(5));
            default: return field(r, 1, 7, DAY_NAMES);
        }
    }

    private static String field(Random r, int min, int max, String[] names) {
        int items = 1 + (r.nextInt(5) == 0 ? r.nextInt(3) : 0);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < items; i++) {
            if (i > 0) {
                b.append(',');
            }
            b.append(item(r, min, max, names));
        }
        return b.toString();
    }

    private static String item(Random r, int min, int max, String[] names) {
        int span = max - min + 1;
        String a = value(r, min, max, names);
        String c = value(r, min, max, names);
        int step = 1 + r.nextInt(span > 12 ? 20 : span + 2);
        if (r.nextInt(25) == 0) { // deliberately broken
            String[] bad = {"", "x", "-", "5-", "-5", "1,,2", "*/0", "99", "0", "*/99", "7/", "1-2-3", String.valueOf(max + 1)};
            return bad[r.nextInt(bad.length)];
        }
        switch (r.nextInt(7)) {
            case 0: return "*";
            case 1: return "*/" + step;
            case 2: return a;
            case 3: return a + "-" + c;
            case 4: return a + "-" + c + "/" + step;
            case 5: return a + "/" + step;
            default: return a;
        }
    }

    private static String value(Random r, int min, int max, String[] names) {
        int v = min + r.nextInt(max - min + 1);
        if (names != null && r.nextInt(3) == 0) {
            return names[(v - 1) % names.length];
        }
        return String.valueOf(v);
    }
}
