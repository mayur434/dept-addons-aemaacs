package com.dept.addons.core.inventory.cron;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * A Quartz cron expression (six fields plus an optional year), parsed and evaluated here.
 *
 * <p>Why this exists: Sling scheduled jobs take a Quartz cron expression and validate it themselves, but neither AEM
 * platform exports a Quartz API, so the Setup console cannot ask Quartz for "the next three runs". This class does it. The
 * Sling validation stays authoritative when the job is scheduled; the test suite compares this evaluator with Quartz
 * itself (test scope only) so the preview cannot drift from what Sling will do.
 *
 * <p>Grammar: {@code sec min hour day-of-month month day-of-week [year]}. Each field accepts {@code *}, lists, ranges
 * (including wrap-around such as {@code 22-2}), steps ({@code 0/15}, {@code 1-10/3}) and month and weekday names.
 * Day-of-month also accepts {@code ?}, {@code L}, {@code L-n}, {@code LW} and {@code nW}; day-of-week also accepts
 * {@code ?}, {@code L}, {@code nL} and {@code n#m}. Exactly one of day-of-month and day-of-week must be {@code ?}.
 * The special day forms stand alone in their field (no list), as in Quartz.
 */
public final class CronExpression {

    public static final int MIN_YEAR = 1970;
    public static final int MAX_YEAR = 2099;

    private static final Map<String, Integer> MONTHS = new HashMap<String, Integer>();
    private static final Map<String, Integer> DAYS = new HashMap<String, Integer>();

    static {
        String[] m = {"JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"};
        for (int i = 0; i < m.length; i++) {
            MONTHS.put(m[i], i + 1);
        }
        String[] d = {"SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"};
        for (int i = 0; i < d.length; i++) {
            DAYS.put(d[i], i + 1);
        }
    }

    private enum Type {
        SECOND(0, 59, 60), MINUTE(0, 59, 60), HOUR(0, 23, 24), DAY_OF_MONTH(1, 31, 31), MONTH(1, 12, 12),
        DAY_OF_WEEK(1, 7, 7), YEAR(MIN_YEAR, MAX_YEAR, -1);

        final int min;
        final int max;
        final int wrap;

        Type(int min, int max, int wrap) {
            this.min = min;
            this.max = max;
            this.wrap = wrap;
        }
    }

    private final String source;
    private final TreeSet<Integer> seconds;
    private final TreeSet<Integer> minutes;
    private final TreeSet<Integer> hours;
    private final TreeSet<Integer> months;
    private final TreeSet<Integer> years; // null: any year

    private final boolean domAny; // "?"
    private final TreeSet<Integer> doms;
    private final boolean domLast;
    private final int domLastOffset; // L-n, 0 when plain L
    private final boolean domLastWeekday;
    private final int domNearestWeekday; // nW, 0 when not used

    private final TreeSet<Integer> dows;
    private final int dowLastOf; // nL, 0 when not used
    private final int dowNthDay; // n#m
    private final int dowNthIndex;

    private CronExpression(String source, Parsed p) {
        this.source = source;
        this.seconds = p.seconds;
        this.minutes = p.minutes;
        this.hours = p.hours;
        this.months = p.months;
        this.years = p.years;
        this.domAny = p.domAny;
        this.doms = p.doms;
        this.domLast = p.domLast;
        this.domLastOffset = p.domLastOffset;
        this.domLastWeekday = p.domLastWeekday;
        this.domNearestWeekday = p.domNearestWeekday;
        this.dows = p.dows;
        this.dowLastOf = p.dowLastOf;
        this.dowNthDay = p.dowNthDay;
        this.dowNthIndex = p.dowNthIndex;
    }

    /** The expression as given (trimmed). */
    public String source() {
        return source;
    }

    /** True when {@link #parse(String)} would accept the expression. */
    public static boolean isValid(String expression) {
        try {
            parse(expression);
            return true;
        } catch (CronParseException e) {
            return false;
        }
    }

    public static CronExpression parse(String expression) throws CronParseException {
        if (expression == null || expression.trim().isEmpty()) {
            throw new CronParseException("The expression is empty");
        }
        String trimmed = expression.trim();
        String[] f = trimmed.toUpperCase(Locale.ROOT).split("\\s+");
        if (f.length != 6 && f.length != 7) {
            throw new CronParseException("Expected 6 or 7 fields (sec min hour day-of-month month day-of-week [year]), found "
                    + f.length);
        }
        Parsed p = new Parsed();
        p.seconds = simple(f[0], Type.SECOND, null);
        p.minutes = simple(f[1], Type.MINUTE, null);
        p.hours = simple(f[2], Type.HOUR, null);
        parseDayOfMonth(f[3], p);
        p.months = simple(f[4], Type.MONTH, MONTHS);
        parseDayOfWeek(f[5], p);
        p.years = f.length == 7 ? simple(f[6], Type.YEAR, null) : null;
        if (p.domAny == p.dowAny) {
            throw new CronParseException(p.domAny
                    ? "Day-of-month and day-of-week cannot both be '?'; use '*' in one of them"
                    : "Specify day-of-month or day-of-week, not both: one of them must be '?'");
        }
        return new CronExpression(trimmed, p);
    }

    // ---------------------------------------------------------------- parsing

    private static final class Parsed {
        TreeSet<Integer> seconds;
        TreeSet<Integer> minutes;
        TreeSet<Integer> hours;
        TreeSet<Integer> months;
        TreeSet<Integer> years;
        boolean domAny;
        TreeSet<Integer> doms = new TreeSet<Integer>();
        boolean domLast;
        int domLastOffset;
        boolean domLastWeekday;
        int domNearestWeekday;
        boolean dowAny;
        TreeSet<Integer> dows = new TreeSet<Integer>();
        int dowLastOf;
        int dowNthDay;
        int dowNthIndex;
    }

    private static void parseDayOfMonth(String f, Parsed p) throws CronParseException {
        if (f.equals("?")) {
            p.domAny = true;
        } else if (f.equals("L")) {
            p.domLast = true;
        } else if (f.equals("LW") || f.equals("WL")) {
            p.domLastWeekday = true;
        } else if (f.startsWith("L-")) {
            int n = number(f.substring(2), 1, 30, "day-of-month offset");
            p.domLast = true;
            p.domLastOffset = n;
        } else if (f.endsWith("W") && f.length() > 1) {
            int n = number(f.substring(0, f.length() - 1), 1, 31, "day-of-month");
            if (n > 28) {
                // Quartz handles a day beyond the end of a short month by calendar overflow, so whether 31W fires in a
                // 30-day month depends on the weekday of the next 1st. Not mirrored on purpose: use LW instead.
                throw new CronParseException("Nearest weekday (nW) supports days 1-28; use LW for the last weekday of the month");
            }
            p.domNearestWeekday = n;
        } else if (f.indexOf('L') >= 0 || f.indexOf('W') >= 0) {
            throw new CronParseException("'L' and 'W' stand alone in the day-of-month field: " + f);
        } else {
            p.doms = simple(f, Type.DAY_OF_MONTH, null);
        }
    }

    private static void parseDayOfWeek(String f, Parsed p) throws CronParseException {
        if (f.equals("?")) {
            p.dowAny = true;
        } else if (f.equals("L")) {
            p.dows.add(7);
        } else if (f.indexOf('#') >= 0) {
            int at = f.indexOf('#');
            int day = weekday(f.substring(0, at));
            int idx = number(f.substring(at + 1), 1, 5, "week of month");
            p.dowNthDay = day;
            p.dowNthIndex = idx;
        } else if (f.endsWith("L") && f.length() > 1) {
            p.dowLastOf = weekday(f.substring(0, f.length() - 1));
        } else if (f.indexOf('L') >= 0) {
            throw new CronParseException("'L' stands alone in the day-of-week field: " + f);
        } else {
            p.dows = simple(f, Type.DAY_OF_WEEK, DAYS);
        }
    }

    private static int weekday(String s) throws CronParseException {
        Integer named = DAYS.get(s);
        return named != null ? named : number(s, 1, 7, "day-of-week");
    }

    private static int number(String s, int min, int max, String what) throws CronParseException {
        if (s.isEmpty() || s.length() > 4) {
            throw new CronParseException("Not a valid " + what + ": '" + s + "'");
        }
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) < '0' || s.charAt(i) > '9') {
                throw new CronParseException("Not a valid " + what + ": '" + s + "'");
            }
        }
        int v = Integer.parseInt(s);
        if (v < min || v > max) {
            throw new CronParseException("The " + what + " " + v + " is outside " + min + "-" + max);
        }
        return v;
    }

    private static int value(String s, Type t, Map<String, Integer> names) throws CronParseException {
        if (names != null && names.containsKey(s)) {
            return names.get(s);
        }
        return number(s, t.min, t.max, t.name().toLowerCase(Locale.ROOT).replace('_', '-'));
    }

    /** One field made of comma separated items: {@code *}, {@code a}, {@code a-b}, each with an optional step. */
    private static TreeSet<Integer> simple(String field, Type t, Map<String, Integer> names) throws CronParseException {
        TreeSet<Integer> out = new TreeSet<Integer>();
        if (field.isEmpty()) {
            throw new CronParseException("Empty field");
        }
        for (String item : field.split(",", -1)) {
            if (item.isEmpty()) {
                throw new CronParseException("Empty item in list: " + field);
            }
            int step = 1;
            String range = item;
            int slash = item.indexOf('/');
            boolean hasStep = slash >= 0;
            if (hasStep) {
                range = item.substring(0, slash);
                step = number(item.substring(slash + 1), 1, 9999, "step");
                int limit = t.wrap > 0 ? t.wrap : 130;
                if (step > limit) {
                    throw new CronParseException("The step " + step + " is larger than the field (" + limit + ")");
                }
            }
            int start;
            int stop;
            if (range.equals("*")) {
                start = t.min;
                stop = t.max;
            } else if (range.indexOf('-') > 0) {
                int dash = range.indexOf('-');
                String a = range.substring(0, dash);
                String b = range.substring(dash + 1);
                boolean nameA = names != null && names.containsKey(a);
                boolean nameB = names != null && names.containsKey(b);
                if (nameA != nameB) {
                    throw new CronParseException("Do not mix names and numbers in one range: " + range);
                }
                if (nameA && hasStep) {
                    throw new CronParseException("A step cannot be combined with names, use numbers: " + item);
                }
                start = value(a, t, names);
                stop = value(b, t, names);
            } else if (range.equals("?") || range.isEmpty()) {
                throw new CronParseException("'?' is only allowed in day-of-month and day-of-week");
            } else {
                if (hasStep && names != null && names.containsKey(range)) {
                    throw new CronParseException("A step cannot be combined with names, use numbers: " + item);
                }
                start = value(range, t, names);
                stop = hasStep ? t.max : start;
            }
            if (stop < start) {
                if (t.wrap < 0) {
                    throw new CronParseException("A year range cannot wrap around: " + item);
                }
                stop += t.wrap;
            }
            for (int i = start; i <= stop; i += step) {
                int v = i;
                if (t.wrap > 0) {
                    v = i % t.wrap;
                    if (v == 0 && (t == Type.MONTH || t == Type.DAY_OF_WEEK || t == Type.DAY_OF_MONTH)) {
                        v = t.wrap;
                    }
                }
                out.add(v);
            }
        }
        return out;
    }

    // ------------------------------------------------------------- evaluation

    /**
     * The next {@code count} fire times strictly after {@code after}, evaluated on the wall clock of the given zone.
     * Quartz fires on the local wall clock: a local time that does not exist (clocks jump forward) is skipped, and a
     * repeated one (clocks go back) fires once, at the later offset.
     */
    public List<ZonedDateTime> nextFireTimes(ZonedDateTime after, int count) {
        List<ZonedDateTime> out = new ArrayList<ZonedDateTime>();
        ZoneId zone = after.getZone();
        LocalDateTime cursor = after.toLocalDateTime();
        int guard = 0;
        while (out.size() < count && guard++ < count * 4 + 100) {
            LocalDateTime next = nextAfter(cursor);
            if (next == null) {
                break;
            }
            cursor = next;
            if (zone.getRules().getValidOffsets(next).isEmpty()) {
                // The local time does not exist (clocks jump forward): Quartz skips it. Jump over the whole gap.
                cursor = zone.getRules().getTransition(next).getDateTimeAfter().minusSeconds(1);
                continue;
            }
            // A repeated local hour (clocks go back) fires once, in standard time, as Quartz does.
            ZonedDateTime z = ZonedDateTime.ofLocal(next, zone, null).withLaterOffsetAtOverlap();
            if (z.isAfter(after) && (out.isEmpty() || z.isAfter(out.get(out.size() - 1)))) {
                out.add(z);
            }
        }
        return out;
    }

    /** The first local date-time strictly after {@code after} that matches, or null when there is none before 2100. */
    LocalDateTime nextAfter(LocalDateTime after) {
        LocalDateTime t = after.withNano(0).plusSeconds(1);
        LocalDate d = t.toLocalDate();
        LocalTime from = t.toLocalTime();
        for (int guard = 0; guard < 60000; guard++) {
            if (d.getYear() > MAX_YEAR) {
                return null;
            }
            if (years != null) {
                Integer y = years.ceiling(d.getYear());
                if (y == null) {
                    return null;
                }
                if (y != d.getYear()) {
                    d = LocalDate.of(y, 1, 1);
                    from = LocalTime.MIN;
                }
            }
            if (!months.contains(d.getMonthValue())) {
                Integer m = months.higher(d.getMonthValue());
                d = m != null ? LocalDate.of(d.getYear(), m, 1) : LocalDate.of(d.getYear() + 1, months.first(), 1);
                from = LocalTime.MIN;
                continue;
            }
            if (dayMatches(d)) {
                LocalTime tm = firstTimeFrom(from);
                if (tm != null) {
                    return LocalDateTime.of(d, tm);
                }
            }
            d = d.plusDays(1);
            from = LocalTime.MIN;
        }
        return null;
    }

    private LocalTime firstTimeFrom(LocalTime from) {
        for (Integer h : hours.tailSet(from.getHour(), true)) {
            boolean sameHour = h == from.getHour();
            for (Integer m : minutes.tailSet(sameHour ? from.getMinute() : 0, true)) {
                boolean sameMinute = sameHour && m == from.getMinute();
                Integer s = seconds.ceiling(sameMinute ? from.getSecond() : 0);
                if (s != null) {
                    return LocalTime.of(h, m, s);
                }
            }
        }
        return null;
    }

    private boolean dayMatches(LocalDate d) {
        return domAny ? dowMatches(d) : domMatches(d);
    }

    private boolean domMatches(LocalDate d) {
        int dom = d.getDayOfMonth();
        int len = d.lengthOfMonth();
        if (domLastWeekday) {
            return dom == lastWeekday(d);
        }
        if (domLast) {
            return dom == len - domLastOffset;
        }
        if (domNearestWeekday > 0) {
            return dom == nearestWeekday(d, domNearestWeekday);
        }
        return doms.contains(dom);
    }

    private static int lastWeekday(LocalDate d) {
        int last = d.lengthOfMonth();
        int dow = quartzDow(d.withDayOfMonth(last));
        return dow == 7 ? last - 1 : dow == 1 ? last - 2 : last;
    }

    private static int nearestWeekday(LocalDate d, int day) {
        int len = d.lengthOfMonth();
        int dow = quartzDow(d.withDayOfMonth(day));
        if (dow == 7) { // Saturday
            return day == 1 ? 3 : day - 1;
        }
        if (dow == 1) { // Sunday
            return day == len ? day - 2 : day + 1;
        }
        return day;
    }

    private boolean dowMatches(LocalDate d) {
        int q = quartzDow(d);
        int dom = d.getDayOfMonth();
        if (dowLastOf > 0) {
            return q == dowLastOf && dom + 7 > d.lengthOfMonth();
        }
        if (dowNthDay > 0) {
            return q == dowNthDay && (dom - 1) / 7 + 1 == dowNthIndex;
        }
        return dows.contains(q);
    }

    /** Quartz numbers the week from Sunday = 1 to Saturday = 7. */
    private static int quartzDow(LocalDate d) {
        return d.getDayOfWeek().getValue() % 7 + 1;
    }

    @Override
    public String toString() {
        return source;
    }
}
