package com.dept.addons.core.audit.summary;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/** The moments of a run as the reports write them. Stored moments are ISO-8601 text. */
public final class Dates {

    private static final DateTimeFormatter WORDS =
            DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm 'UTC'", Locale.ENGLISH).withZone(ZoneOffset.UTC);

    private Dates() {
    }

    /** The moment, or null when the text is empty or not a moment. */
    public static Instant parse(String iso) {
        if (iso == null || iso.isEmpty()) {
            return null;
        }
        try {
            return DateTimeFormatter.ISO_OFFSET_DATE_TIME.parse(iso, Instant::from);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    public static String words(Instant moment) {
        return WORDS.format(moment);
    }

    /** The moment in words, or the stored text when it cannot be read. */
    public static String words(String iso) {
        Instant moment = parse(iso);
        return moment == null ? (iso == null ? "" : iso) : words(moment);
    }
}
