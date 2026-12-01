package com.dept.addons.core.audit.report;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * A cell of a report. Its value is text, a {@link Number}, a {@link Percent}, an {@link Instant}, a {@link Link} or nothing;
 * each kind is written with its own cell type, never as a formula.
 */
final class Cell {

    /** A share, given as 0 to 100 and written as a percentage. */
    static final class Percent {
        final double value;

        Percent(double value) {
            this.value = value;
        }

        boolean whole() {
            return value == Math.rint(value);
        }

        @Override
        public String toString() {
            return (whole() ? Long.toString(Math.round(value)) : Double.toString(value)) + "%";
        }
    }

    /** Text that leads to another sheet of the same report. */
    static final class Link {
        final String text;
        /** The name of the sheet. */
        final String sheet;

        Link(String text, String sheet) {
            this.text = text;
            this.sheet = sheet;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    private static final DateTimeFormatter MOMENT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'", Locale.ROOT).withZone(ZoneOffset.UTC);

    final Object value;
    final Look look;
    /** The columns the cell covers; used on a {@link TextSheet} only. */
    final int span;

    private Cell(Object value, Look look, int span) {
        this.value = value;
        this.look = look;
        this.span = span;
    }

    static Cell of(Object value) {
        return new Cell(value, Look.BODY, 1);
    }

    static Cell of(Object value, Look look) {
        return new Cell(value, look, 1);
    }

    Cell across(int columns) {
        return new Cell(value, look, columns);
    }

    /** The value as plain text, as the CSV files write it; "" for none. */
    static String text(Object value) {
        if (value == null) {
            return "";
        }
        return value instanceof Instant ? MOMENT.format((Instant) value) : value.toString();
    }
}
