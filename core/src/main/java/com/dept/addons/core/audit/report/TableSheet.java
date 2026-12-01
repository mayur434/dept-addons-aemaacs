package com.dept.addons.core.audit.report;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;

/**
 * A table with one row per entry, so that it can be filtered and sorted. A column that is empty on every row is left out.
 *
 * @param <T> what one row describes
 */
final class TableSheet<T> extends ReportSheet {

    static final class Column<T> {
        final String header;
        private final Function<T, ?> value;
        /** In characters; the width follows the content between the two. */
        int minWidth = 6;
        int maxWidth = 40;
        boolean centred;
        private Function<T, Look> look;

        private Column(String header, Function<T, ?> value) {
            this.header = header;
            this.value = value;
        }

        Column<T> centred() {
            this.centred = true;
            return this;
        }

        /** The widest the column may get before its text wraps. */
        Column<T> max(int characters) {
            this.maxWidth = characters;
            return this;
        }

        Column<T> min(int characters) {
            this.minWidth = characters;
            return this;
        }

        /** The look of a cell; null means the normal one. */
        Column<T> look(Function<T, Look> chosen) {
            this.look = chosen;
            return this;
        }

        /** See {@link Cell} for what a value may be. */
        Object value(T item) {
            return value.apply(item);
        }

        Look lookOf(T item) {
            Look chosen = look == null ? null : look.apply(item);
            return chosen == null ? Look.BODY : chosen;
        }
    }

    /** The heading above the table: what it holds, with its figures. */
    final String subtitle;
    /** A sentence above the headings; "" for none. */
    String note = "";
    /** Written when there is no entry. */
    final String emptyMessage;
    final Collection<T> items;
    private final List<Column<T>> columns = new ArrayList<Column<T>>();
    /** A small second table below this one, headed by its subtitle; null for none. */
    TableSheet<?> appendix;

    TableSheet(String name, String subtitle, String emptyMessage, Collection<T> items) {
        super(name);
        this.subtitle = subtitle;
        this.emptyMessage = emptyMessage;
        this.items = items;
    }

    Column<T> column(String header, Function<T, ?> value) {
        Column<T> column = new Column<T>(header, value);
        columns.add(column);
        return column;
    }

    /** The columns that hold something on at least one row; all of them for an empty table. */
    List<Column<T>> columns() {
        if (items.isEmpty()) {
            return columns;
        }
        List<Column<T>> open = new ArrayList<Column<T>>(columns);
        List<Column<T>> used = new ArrayList<Column<T>>();
        for (T item : items) {
            for (int i = open.size() - 1; i >= 0; i--) {
                if (!Cell.text(open.get(i).value(item)).isEmpty()) {
                    used.add(open.remove(i));
                }
            }
            if (open.isEmpty()) {
                break;
            }
        }
        List<Column<T>> ordered = new ArrayList<Column<T>>(columns);
        ordered.retainAll(used);
        return ordered;
    }
}
