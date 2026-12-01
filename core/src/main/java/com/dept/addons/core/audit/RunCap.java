package com.dept.addons.core.audit;

import java.time.Duration;

/** How many runs may start in a rolling time window. Anything outside the allowed ranges becomes the strictest rule. */
public final class RunCap {

    public static final int MAX_RUNS = 24;
    public static final int MAX_WINDOW_HOURS = 720;

    /** The production rule, used whenever a configuration is missing or unusable. */
    public static final RunCap STRICTEST = new RunCap(1, 72);

    public final int maxRuns;
    public final int windowHours;

    private RunCap(int maxRuns, int windowHours) {
        this.maxRuns = maxRuns;
        this.windowHours = windowHours;
    }

    public static boolean isUsable(int maxRuns, int windowHours) {
        return maxRuns >= 1 && maxRuns <= MAX_RUNS && windowHours >= 1 && windowHours <= MAX_WINDOW_HOURS;
    }

    public static RunCap of(int maxRuns, int windowHours) {
        return isUsable(maxRuns, windowHours) ? new RunCap(maxRuns, windowHours) : STRICTEST;
    }

    /** The limit in words, for messages: "1 run in 3 days", "5 runs in 24 hours". */
    public String describe() {
        String runs = maxRuns + (maxRuns == 1 ? " run" : " runs");
        boolean days = windowHours % 24 == 0 && windowHours > 24;
        return runs + " in " + (days ? windowHours / 24 + " days" : windowHours + (windowHours == 1 ? " hour" : " hours"));
    }

    public Duration window() {
        return Duration.ofHours(windowHours);
    }
}
