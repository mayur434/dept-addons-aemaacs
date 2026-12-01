package com.dept.addons.core.audit.report;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A sheet laid out line by line on a fixed grid: a dashboard of facts and small tables. */
final class TextSheet extends ReportSheet {

    enum Kind {
        TITLE, SUBTITLE, SECTION, HEADER, ROW, TEXT, BLANK,
        /** What follows starts a new printed page. */
        PAGE
    }

    static final class Line {
        final Kind kind;
        final List<Cell> cells;

        private Line(Kind kind, List<Cell> cells) {
            this.kind = kind;
            this.cells = cells;
        }
    }

    /** The width of each column, in characters. */
    final int[] widths;
    final List<Line> lines = new ArrayList<Line>();

    TextSheet(String name, int... widths) {
        super(name);
        this.widths = widths;
    }

    TextSheet title(String text) {
        return full(Kind.TITLE, Cell.of(text, Look.TITLE));
    }

    TextSheet subtitle(String text) {
        return full(Kind.SUBTITLE, Cell.of(text, Look.SUBTITLE));
    }

    TextSheet section(String text) {
        return full(Kind.SECTION, Cell.of(text, Look.SECTION));
    }

    /** The headings of a small table; a {@link Cell} may cover several columns. */
    TextSheet header(Object... names) {
        List<Cell> cells = new ArrayList<Cell>();
        for (Object name : names) {
            cells.add(name instanceof Cell ? (Cell) name : Cell.of(name, Look.HEADER));
        }
        lines.add(new Line(Kind.HEADER, cells));
        return this;
    }

    /** A row of a table; plain values are written as body cells. */
    TextSheet row(Object... values) {
        List<Cell> cells = new ArrayList<Cell>();
        for (Object value : values) {
            cells.add(value instanceof Cell ? (Cell) value : Cell.of(value));
        }
        lines.add(new Line(Kind.ROW, cells));
        return this;
    }

    /** A sentence, written across the sheet. */
    TextSheet text(String sentence) {
        return full(Kind.TEXT, Cell.of(sentence, Look.NOTE));
    }

    TextSheet blank() {
        lines.add(new Line(Kind.BLANK, new ArrayList<Cell>()));
        return this;
    }

    TextSheet page() {
        lines.add(new Line(Kind.PAGE, new ArrayList<Cell>()));
        return this;
    }

    private TextSheet full(Kind kind, Cell cell) {
        lines.add(new Line(kind, Arrays.asList(cell.across(widths.length))));
        return this;
    }
}
