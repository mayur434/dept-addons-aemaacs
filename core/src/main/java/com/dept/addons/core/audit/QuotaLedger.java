package com.dept.addons.core.audit;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * The rule behind the run limit, without any storage: a list of {@code runId@startMillis} entries and the question whether
 * one more run may start. A run counts once, from the moment it starts, whatever its outcome.
 */
public final class QuotaLedger {

    private QuotaLedger() {
    }

    /** The answer, with what to store if the run starts. */
    public static final class Decision {
        public final boolean allowed;
        /** When the next run may start; null while runs are left. */
        public final Instant nextAllowedAt;
        /** The runs still available after this decision. */
        public final int runsLeft;
        /** The entries to store: only those inside the window, plus this run when it is allowed. */
        public final List<String> entries;

        private Decision(boolean allowed, Instant nextAllowedAt, int runsLeft, List<String> entries) {
            this.allowed = allowed;
            this.nextAllowedAt = nextAllowedAt;
            this.runsLeft = runsLeft;
            this.entries = Collections.unmodifiableList(entries);
        }
    }

    private static final class Entry {
        final String runId;
        final Instant start;

        Entry(String runId, Instant start) {
            this.runId = runId;
            this.start = start;
        }

        String text() {
            return runId + "@" + start.toEpochMilli();
        }
    }

    /** May the run start now? A run already in the ledger (a repeated job) is allowed and not counted again. */
    public static Decision enter(String[] stored, RunCap cap, Instant now, String runId) {
        List<Entry> current = current(stored, cap, now);
        for (Entry entry : current) {
            if (entry.runId.equals(runId)) {
                return decision(true, current, cap);
            }
        }
        if (current.size() >= cap.maxRuns) {
            return decision(false, current, cap);
        }
        current.add(new Entry(runId, now));
        return decision(true, current, cap);
    }

    /** The state of the limit, for the console: nothing is added. */
    public static Decision peek(String[] stored, RunCap cap, Instant now) {
        List<Entry> current = current(stored, cap, now);
        return decision(current.size() < cap.maxRuns, current, cap);
    }

    /** Entries inside the window, oldest first. A start in the future (a clock set back) counts from now. */
    private static List<Entry> current(String[] stored, RunCap cap, Instant now) {
        List<Entry> out = new ArrayList<Entry>();
        if (stored == null) {
            return out;
        }
        Instant cutOff = now.minus(cap.window());
        for (String text : stored) {
            int at = text == null ? -1 : text.lastIndexOf('@');
            if (at <= 0) {
                continue;
            }
            try {
                Instant start = Instant.ofEpochMilli(Long.parseLong(text.substring(at + 1)));
                if (start.isAfter(now)) {
                    start = now;
                }
                if (start.isAfter(cutOff)) {
                    out.add(new Entry(text.substring(0, at), start));
                }
            } catch (NumberFormatException e) {
                // not written by this add-on: it cannot be dated, so it is dropped
                continue;
            }
        }
        Collections.sort(out, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                return a.start.compareTo(b.start);
            }
        });
        return out;
    }

    private static Decision decision(boolean allowed, List<Entry> entries, RunCap cap) {
        int left = Math.max(0, cap.maxRuns - entries.size());
        Instant next = left > 0 ? null : entries.get(entries.size() - cap.maxRuns).start.plus(cap.window());
        List<String> texts = new ArrayList<String>();
        for (Entry entry : entries) {
            texts.add(entry.text());
        }
        return new Decision(allowed, next, left, texts);
    }
}
