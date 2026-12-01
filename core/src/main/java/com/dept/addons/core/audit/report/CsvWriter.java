package com.dept.addons.core.audit.report;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Writes a report without Apache POI: a ZIP with one CSV file per table and {@code summary.md} for the rest, so that
 * everything the workbook would hold is in it. Text that a spreadsheet program could take for a formula is escaped ({@link SafeText#csv(String)}).
 */
final class CsvWriter {

    static final String SUMMARY = "summary.md";
    /** Makes spreadsheet programs read the file as UTF-8. */
    private static final String BOM = "﻿";
    private static final String MARKDOWN = "\\`*_[]<>|#";

    private CsvWriter() {
    }

    /** @throws Stopped when {@code stop} says so, between two sheets or while one is written */
    static void write(ReportBook book, OutputStream out, BooleanSupplier stop) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            StringBuilder summary = new StringBuilder();
            summary.append("# ").append(markdown(book.title)).append("\n\n");
            summary.append(markdown(book.contentRead)).append("\n\n");
            summary.append("This server could not create an Excel file, so the report is a set of CSV files.\n");
            for (ReportSheet sheet : book.sheets) {
                if (stop.getAsBoolean()) {
                    throw new Stopped();
                }
                if (sheet instanceof TextSheet) {
                    text((TextSheet) sheet, summary);
                } else {
                    table((TableSheet<?>) sheet, sheet.name + ".csv", zip, summary, stop);
                }
            }
            zip.putNextEntry(new ZipEntry(SUMMARY));
            zip.write(summary.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    private static <T> void table(TableSheet<T> sheet, String file, ZipOutputStream zip, StringBuilder summary,
            BooleanSupplier stop) throws IOException {
        zip.putNextEntry(new ZipEntry(file));
        // closing the writer would close the whole ZIP
        Writer out = new BufferedWriter(new OutputStreamWriter(zip, StandardCharsets.UTF_8));
        out.write(BOM);
        List<TableSheet.Column<T>> columns = sheet.columns();
        List<Object> line = new ArrayList<Object>();
        for (TableSheet.Column<T> column : columns) {
            line.add(column.header);
        }
        record(out, line);
        long rows = 0;
        for (T item : sheet.items) {
            if (++rows % XlsxWriter.STOP_EVERY == 0 && stop.getAsBoolean()) {
                throw new Stopped();
            }
            line.clear();
            for (TableSheet.Column<T> column : columns) {
                line.add(column.value(item));
            }
            record(out, line);
        }
        out.flush();
        zip.closeEntry();

        summary.append("\n## ").append(markdown(file.substring(0, file.length() - 4))).append("\n\n");
        summary.append(markdown(sheet.subtitle)).append("\n\n");
        if (!sheet.note.isEmpty()) {
            summary.append(markdown(sheet.note)).append("\n\n");
        }
        if (rows == 0) {
            summary.append(markdown(sheet.emptyMessage)).append("\n\n");
        }
        summary.append(markdown(file)).append(": ").append(rows).append(rows == 1 ? " row.\n" : " rows.\n");
        if (sheet.appendix != null) {
            table(sheet.appendix, sheet.appendix.name + ".csv", zip, summary, stop);
        }
    }

    private static void record(Writer out, List<Object> values) throws IOException {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                out.write(',');
            }
            Object value = values.get(i);
            if (value instanceof Number) {
                out.write(value.toString());
            } else if (value != null) {
                out.write('"');
                out.write(SafeText.csv(Cell.text(value)).replace("\"", "\"\""));
                out.write('"');
            }
        }
        out.write("\r\n");
    }

    private static void text(TextSheet sheet, StringBuilder out) {
        out.append("\n## ").append(markdown(sheet.name)).append('\n');
        boolean table = false;
        for (TextSheet.Line line : sheet.lines) {
            if (line.kind != TextSheet.Kind.ROW) {
                table = false;
            }
            switch (line.kind) {
                case TITLE:
                case SECTION:
                    out.append("\n### ").append(markdown(line.cells.get(0).value)).append("\n\n");
                    break;
                case SUBTITLE:
                case TEXT:
                    out.append(markdown(line.cells.get(0).value)).append("\n\n");
                    break;
                case HEADER:
                    out.append('\n');
                    row(line, out);
                    out.append('|');
                    for (int i = 0; i < line.cells.size(); i++) {
                        out.append(" --- |");
                    }
                    out.append('\n');
                    table = true;
                    break;
                case ROW:
                    if (table) {
                        row(line, out);
                    } else {
                        list(line, out);
                    }
                    break;
                default:
                    break;
            }
        }
    }

    private static void row(TextSheet.Line line, StringBuilder out) {
        out.append('|');
        for (Cell cell : line.cells) {
            out.append(' ').append(markdown(cell.value)).append(" |");
        }
        out.append('\n');
    }

    /** A line outside a table, such as a label and its value. */
    private static void list(TextSheet.Line line, StringBuilder out) {
        StringBuilder text = new StringBuilder();
        for (Cell cell : line.cells) {
            String value = markdown(cell.value);
            if (!value.isEmpty()) {
                text.append(text.length() == 0 ? "" : ": ").append(value);
            }
        }
        if (text.length() > 0) {
            out.append("- ").append(text).append('\n');
        }
    }

    /** One line of text that Markdown shows as it is: no markup, links or HTML from the repository. */
    private static String markdown(Object value) {
        if (value == null) {
            return "";
        }
        String text = SafeText.clean(Cell.text(value)).replaceAll("[\\r\\n\\t]+", " ");
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            if (MARKDOWN.indexOf(text.charAt(i)) >= 0) {
                out.append('\\');
            }
            out.append(text.charAt(i));
        }
        return out.toString();
    }
}
