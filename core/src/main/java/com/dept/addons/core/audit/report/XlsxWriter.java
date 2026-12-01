package com.dept.addons.core.audit.report;

import java.io.IOException;
import java.io.OutputStream;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.apache.poi.common.usermodel.HyperlinkType;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.ExtendedColor;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Hyperlink;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellAddress;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;

/**
 * Writes a report as an Excel workbook with Apache POI, which AEM provides. This is the only class that uses POI, so that
 * a server without it can still write the CSV files. Rows are streamed to temporary files, which are removed at the end.
 * Every value is written as text, a number or a date; nothing is ever written as a formula.
 */
final class XlsxWriter {

    /** The rows POI keeps in memory for each sheet. */
    private static final int WINDOW = 100;
    /** The stop signal is asked for after this many rows, besides between sheets. */
    static final int STOP_EVERY = 500;
    /** What a column of figures holds where there is nothing to count. */
    static final String NOT_APPLICABLE = "n/a";
    private static final String FOOTER = "Confidential";
    private static final float LINE = 13.5f;
    /** Characters of body text that fit one unit of column width, which is measured in the larger default font. */
    private static final double BODY_FIT = 1.15;
    private static final float MOST_HEIGHT = 405f;
    /** The day Excel counts from, 30 December 1899, in days before 1 January 1970. */
    private static final double EXCEL_EPOCH = 25569;

    /** The widest table, in characters, that is still readable when fitted to a landscape A4 page. */
    private static final int A4_FITS = 190;

    private static final String NAVY = "1B2A41";
    private static final String INK = "1F2933";
    private static final String GREY = "5B6777";
    private static final String PALE = "EEF1F6";
    private static final String ZEBRA = "F7F9FC";
    private static final String LINK = "1F56C4";
    private static final String WHITE = "FFFFFF";

    private final SXSSFWorkbook workbook;
    private final ReportBook book;
    private final ExcelLimits limits;
    private final BooleanSupplier stop;
    private final Map<String, CellStyle> styles = new HashMap<String, CellStyle>();
    private final Map<String, XSSFFont> fonts = new HashMap<String, XSSFFont>();
    private int rows;

    private XlsxWriter(SXSSFWorkbook workbook, ReportBook book, ExcelLimits limits, BooleanSupplier stop) {
        this.workbook = workbook;
        this.book = book;
        this.limits = limits;
        this.stop = stop;
    }

    /** @throws Stopped when {@code stop} says so, between two sheets or while one is written */
    static void write(ReportBook book, OutputStream out, ExcelLimits limits, BooleanSupplier stop) throws IOException {
        SXSSFWorkbook workbook = new SXSSFWorkbook(WINDOW);
        try {
            workbook.setCompressTempFiles(true);
            XlsxWriter writer = new XlsxWriter(workbook, book, limits, stop);
            for (ReportSheet sheet : book.sheets) {
                writer.check();
                if (sheet instanceof TextSheet) {
                    writer.text((TextSheet) sheet);
                } else {
                    writer.table((TableSheet<?>) sheet);
                }
            }
            workbook.setActiveSheet(0);
            workbook.write(out);
        } finally {
            // removes the temporary files, also after a failure
            workbook.dispose();
            workbook.close();
        }
    }

    private void check() {
        if (stop.getAsBoolean()) {
            throw new Stopped();
        }
    }

    private void counted() {
        if (++rows % STOP_EVERY == 0) {
            check();
        }
    }

    private void text(TextSheet source) {
        Sheet sheet = workbook.createSheet(source.name);
        sheet.setDisplayGridlines(false);
        int columns = source.widths.length;
        for (int i = 0; i < columns; i++) {
            sheet.setColumnWidth(i, source.widths[i] * 256);
        }
        int at = 0;
        for (TextSheet.Line line : source.lines) {
            if (line.kind == TextSheet.Kind.PAGE) {
                sheet.setRowBreak(at - 1);
                continue;
            }
            Row row = sheet.createRow(at);
            float height = 8;
            int column = 0;
            for (com.dept.addons.core.audit.report.Cell value : line.cells) {
                int width = 0;
                for (int i = column; i < column + value.span; i++) {
                    width += source.widths[i];
                }
                CellStyle style = style(value.look, align(line.kind, value), format(value.value), false);
                put(row, column, value.value, style);
                for (int i = column + 1; i < column + value.span; i++) {
                    put(row, i, null, style);
                }
                if (value.span > 1) {
                    sheet.addMergedRegionUnsafe(new CellRangeAddress(at, at, column, column + value.span - 1));
                }
                height = Math.max(height, height(value.look, com.dept.addons.core.audit.report.Cell.text(value.value), width));
                column += value.span;
            }
            if (line.kind == TextSheet.Kind.SECTION) {
                height = 26;
            }
            row.setHeightInPoints(Math.min(MOST_HEIGHT, height));
            at++;
        }
        sheet.setActiveCell(new CellAddress(0, 0));
        page(sheet);
    }

    private static HorizontalAlignment align(TextSheet.Kind kind, com.dept.addons.core.audit.report.Cell cell) {
        if (cell.look == Look.GREEN || cell.look == Look.AMBER || cell.look == Look.RED || cell.look == Look.NEUTRAL
                || cell.look == Look.HERO) {
            return HorizontalAlignment.CENTER;
        }
        // figures of the small tables stand in the middle of their column
        return cell.value instanceof Number || cell.value instanceof com.dept.addons.core.audit.report.Cell.Percent
                ? HorizontalAlignment.CENTER : HorizontalAlignment.LEFT;
    }

    private static float height(Look look, String text, int width) {
        switch (look) {
            case TITLE:
                return 36;
            case HERO:
                return 40;
            case SUBTITLE:
                return 6 + 15 * lines(text, width * 0.9);
            case HEADER:
                return 6 + LINE * lines(text, width);
            default:
                return 4 + LINE * lines(text, width * (look == Look.STRONG ? 1.05 : BODY_FIT));
        }
    }

    /** The lines a text takes when it wraps between words in a cell this many characters wide. */
    static int lines(String text, double width) {
        int most = Math.max(1, (int) width - 1);
        int lines = 0;
        for (String paragraph : text.split("\n", -1)) {
            lines++;
            int used = 0;
            int start = 0;
            while (start < paragraph.length()) {
                int space = paragraph.indexOf(' ', start);
                int end = space < 0 ? paragraph.length() : space + 1;
                int word = end - start;
                if (used > 0 && used + word - (space < 0 ? 0 : 1) > most) {
                    lines++;
                    used = 0;
                }
                // a word longer than a line, such as a path, is broken
                while (word > most + (space < 0 ? 0 : 1)) {
                    lines++;
                    word -= most;
                }
                used += word;
                start = end;
            }
        }
        return lines;
    }

    /** The sheet being filled; a table continues on another one when it is full. */
    private static final class Part {
        private Sheet sheet;
        private int number;
        private int header;
        private int next;
        private int dataRows;
    }

    private <T> void table(TableSheet<T> source) {
        List<TableSheet.Column<T>> columns = source.columns();
        Layout layout = layout(source, columns);
        int[] widths = layout.widths;
        int parts = Math.max(1, (int) ((source.items.size() + (long) limits.dataRows - 1) / limits.dataRows));
        Part part = open(source, columns, layout, 1, parts);
        for (T item : source.items) {
            counted();
            if (part.dataRows >= limits.dataRows) {
                close(source, part, columns.size());
                part = open(source, columns, layout, part.number + 1, parts);
            }
            row(part.sheet.createRow(part.next++), columns, layout, item, part.dataRows % 2 == 1);
            part.dataRows++;
        }
        if (source.items.isEmpty()) {
            banner(part.sheet, part.sheet.createRow(part.next++), source.emptyMessage, Look.NOTE, widths);
        }
        close(source, part, columns.size());
    }

    private <T> void row(Row row, List<TableSheet.Column<T>> columns, Layout layout, T item, boolean zebra) {
        int lines = 1;
        for (int c = 0; c < columns.size(); c++) {
            TableSheet.Column<T> column = columns.get(c);
            Object value = column.value(item);
            Look look = column.lookOf(item);
            put(row, c, value, style(look, layout.align(c), format(value), zebra));
            if (!(value instanceof Instant)) {
                lines = Math.max(lines, lines(com.dept.addons.core.audit.report.Cell.text(value), layout.widths[c] * BODY_FIT));
            }
        }
        row.setHeightInPoints(Math.min(MOST_HEIGHT, 4 + LINE * lines));
    }

    /** How the columns of a table are laid out, worked out from all its rows. */
    private static final class Layout {
        private final int[] widths;
        /** A column of figures, or one asked to be centred: it and its heading stand in the middle. */
        private final boolean[] centred;

        private Layout(int[] widths, boolean[] centred) {
            this.widths = widths;
            this.centred = centred;
        }

        private HorizontalAlignment align(int column) {
            return centred[column] ? HorizontalAlignment.CENTER : HorizontalAlignment.LEFT;
        }
    }

    /** Each column as wide as its longest value and its heading need, within the limits of the column. */
    private <T> Layout layout(TableSheet<T> source, List<TableSheet.Column<T>> columns) {
        int[] longest = new int[columns.size()];
        boolean[] figures = new boolean[columns.size()];
        boolean[] words = new boolean[columns.size()];
        for (T item : source.items) {
            counted();
            for (int c = 0; c < longest.length; c++) {
                Object value = columns.get(c).value(item);
                if (value instanceof Number || value instanceof com.dept.addons.core.audit.report.Cell.Percent) {
                    figures[c] = true;
                } else if (value != null && !"".equals(value) && !NOT_APPLICABLE.equals(value)) {
                    words[c] = true;
                }
                if (value instanceof Instant) {
                    longest[c] = Math.max(longest[c], 17);
                } else {
                    for (String line : com.dept.addons.core.audit.report.Cell.text(value).split("\n")) {
                        longest[c] = Math.max(longest[c], line.length());
                    }
                }
            }
        }
        int[] widths = new int[longest.length];
        for (int c = 0; c < widths.length; c++) {
            TableSheet.Column<T> column = columns.get(c);
            int word = 0;
            for (String part : column.header.split(" ")) {
                word = Math.max(word, part.length());
            }
            // room for the filter button, and a heading of at most two lines
            int heading = Math.max(word + 4, (column.header.length() + 1) / 2 + 4);
            int content = longest[c] + 2;
            widths[c] = Math.max(Math.max(column.minWidth, heading), Math.min(content, column.maxWidth));
        }
        boolean[] centred = new boolean[widths.length];
        for (int c = 0; c < widths.length; c++) {
            centred[c] = columns.get(c).centred || figures[c] && !words[c];
        }
        return new Layout(widths, centred);
    }

    private <T> Part open(TableSheet<T> source, List<TableSheet.Column<T>> columns, Layout layout, int number, int parts) {
        int[] widths = layout.widths;
        Part part = new Part();
        part.number = number;
        String name = number == 1 ? source.name : source.name + " (" + number + ")";
        part.sheet = workbook.createSheet(name);
        part.sheet.setDisplayGridlines(false);
        for (int c = 0; c < widths.length; c++) {
            part.sheet.setColumnWidth(c, widths[c] * 256);
        }
        Row title = part.sheet.createRow(part.next++);
        banner(part.sheet, title, name, Look.TITLE, widths);
        String subtitle = source.subtitle;
        if (parts > 1) {
            subtitle += " Too long for one sheet: part " + number + " of " + parts + ".";
        }
        banner(part.sheet, part.sheet.createRow(part.next++), subtitle, Look.SUBTITLE, widths);
        if (!source.note.isEmpty()) {
            banner(part.sheet, part.sheet.createRow(part.next++), source.note, Look.NOTE, widths);
        }
        part.sheet.createRow(part.next++).setHeightInPoints(8);
        part.header = part.next++;
        header(part.sheet.createRow(part.header), columns, layout);
        part.sheet.createFreezePane(0, part.header + 1);
        part.sheet.setRepeatingRows(new CellRangeAddress(part.header, part.header, -1, -1));
        part.sheet.setActiveCell(new CellAddress(part.header + 1, 0));
        return part;
    }

    private <T> void header(Row row, List<TableSheet.Column<T>> columns, Layout layout) {
        int lines = 1;
        for (int c = 0; c < columns.size(); c++) {
            String heading = columns.get(c).header;
            put(row, c, heading, style(Look.HEADER, layout.align(c), null, false));
            lines = Math.max(lines, lines(heading, layout.widths[c]));
        }
        row.setHeightInPoints(10 + LINE * lines);
    }

    private <T> void close(TableSheet<T> source, Part part, int columns) {
        part.sheet.setAutoFilter(new CellRangeAddress(part.header, Math.max(part.header, part.next - 1), 0, columns - 1));
        if (source.appendix != null) {
            appendix(part, source.appendix, columns);
        }
        int width = 0;
        for (int c = 0; c < columns; c++) {
            width += part.sheet.getColumnWidth(c) / 256;
        }
        page(part.sheet);
        // a wide table stays readable on the larger paper
        if (width > A4_FITS) {
            part.sheet.getPrintSetup().setPaperSize(PrintSetup.A3_PAPERSIZE);
        }
    }

    /** The second table uses the columns of the first, which it may not outnumber; it widens what is too narrow. */
    private <T> void appendix(Part part, TableSheet<T> table, int mainColumns) {
        List<TableSheet.Column<T>> columns = table.columns();
        Layout own = layout(table, columns);
        int[] needed = own.widths;
        int[] widths = new int[Math.max(mainColumns, needed.length)];
        for (int c = 0; c < widths.length; c++) {
            int now = c < mainColumns ? part.sheet.getColumnWidth(c) / 256 : 0;
            widths[c] = Math.max(now, c < needed.length ? needed[c] : 0);
            part.sheet.setColumnWidth(c, widths[c] * 256);
        }
        part.sheet.createRow(part.next++).setHeightInPoints(16);
        Row section = part.sheet.createRow(part.next++);
        banner(part.sheet, section, table.subtitle, Look.SECTION, widths);
        section.setHeightInPoints(26);
        // the lines of a row follow the widths the sheet ends up with
        Layout layout = new Layout(widths, own.centred);
        header(part.sheet.createRow(part.next++), columns, layout);
        int at = 0;
        for (T item : table.items) {
            counted();
            row(part.sheet.createRow(part.next++), columns, layout, item, at++ % 2 == 1);
        }
    }

    /** One text across all the columns of a table. */
    private void banner(Sheet sheet, Row row, String text, Look look, int[] widths) {
        CellStyle style = style(look, HorizontalAlignment.LEFT, null, false);
        int total = 0;
        for (int c = 0; c < widths.length; c++) {
            put(row, c, c == 0 ? text : null, style);
            total += widths[c];
        }
        if (widths.length > 1) {
            sheet.addMergedRegionUnsafe(new CellRangeAddress(row.getRowNum(), row.getRowNum(), 0, widths.length - 1));
        }
        row.setHeightInPoints(Math.min(MOST_HEIGHT, height(look, text, total)));
    }

    private void page(Sheet sheet) {
        sheet.setFitToPage(true);
        sheet.setHorizontallyCenter(true);
        PrintSetup print = sheet.getPrintSetup();
        print.setPaperSize(PrintSetup.A4_PAPERSIZE);
        print.setLandscape(true);
        print.setFitWidth((short) 1);
        print.setFitHeight((short) 0);
        sheet.setMargin(Sheet.LeftMargin, 0.35);
        sheet.setMargin(Sheet.RightMargin, 0.35);
        sheet.setMargin(Sheet.TopMargin, 0.45);
        sheet.setMargin(Sheet.BottomMargin, 0.6);
        sheet.getFooter().setLeft(FOOTER);
        sheet.getFooter().setCenter("Page &P of &N");
        sheet.getFooter().setRight(book.title);
    }

    /** Numbers and dates with their own cell types, everything else as text, which is never evaluated. */
    private void put(Row row, int column, Object value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellStyle(style);
        if (value instanceof Number) {
            cell.setCellValue(((Number) value).doubleValue());
        } else if (value instanceof com.dept.addons.core.audit.report.Cell.Percent) {
            cell.setCellValue(((com.dept.addons.core.audit.report.Cell.Percent) value).value / 100);
        } else if (value instanceof Instant) {
            // the serial number of the moment in UTC, whatever the time zone of the server
            cell.setCellValue(((Instant) value).getEpochSecond() / 86400.0 + EXCEL_EPOCH);
        } else if (value != null) {
            String text = SafeText.cell(value.toString());
            if (!text.isEmpty()) {
                cell.setCellValue(text);
            }
            if (value instanceof com.dept.addons.core.audit.report.Cell.Link) {
                link(cell, ((com.dept.addons.core.audit.report.Cell.Link) value).sheet, style);
            }
        }
    }

    private void link(Cell cell, String sheet, CellStyle plain) {
        Hyperlink link = workbook.getCreationHelper().createHyperlink(HyperlinkType.DOCUMENT);
        link.setAddress("'" + sheet + "'!A1");
        cell.setHyperlink(link);
        String key = "link " + plain.getIndex();
        CellStyle style = styles.get(key);
        if (style == null) {
            style = workbook.createCellStyle();
            style.cloneStyleFrom(plain);
            style.setFont(font(10, false, true, LINK));
            styles.put(key, style);
        }
        cell.setCellStyle(style);
    }

    private static String format(Object value) {
        if (value instanceof Integer || value instanceof Long) {
            return "#,##0";
        }
        if (value instanceof Number) {
            return "#,##0.0";
        }
        if (value instanceof com.dept.addons.core.audit.report.Cell.Percent) {
            return ((com.dept.addons.core.audit.report.Cell.Percent) value).whole() ? "0%" : "0.0%";
        }
        return value instanceof Instant ? "d mmm yyyy, hh:mm" : null;
    }

    private CellStyle style(Look look, HorizontalAlignment align, String format, boolean zebra) {
        String key = look.name() + align + format + zebra;
        CellStyle found = styles.get(key);
        if (found != null) {
            return found;
        }
        CellStyle style = workbook.createCellStyle();
        style.setWrapText(true);
        style.setVerticalAlignment(look == Look.TITLE || look == Look.HEADER || look == Look.HERO || look == Look.SUBTITLE
                ? VerticalAlignment.CENTER : look == Look.SECTION ? VerticalAlignment.BOTTOM : VerticalAlignment.TOP);
        style.setAlignment(align);
        if (format != null) {
            style.setDataFormat(workbook.createDataFormat().getFormat(format));
        }
        String ink = INK;
        String fill = zebra ? ZEBRA : null;
        boolean bold = false;
        boolean grid = false;
        int size = 10;
        switch (look) {
            case BODY:
                grid = true;
                break;
            case STRONG:
                bold = true;
                grid = true;
                break;
            case LABEL:
                ink = GREY;
                bold = true;
                grid = true;
                break;
            case MUTED:
                ink = GREY;
                grid = true;
                break;
            case TITLE:
                ink = WHITE;
                fill = NAVY;
                bold = true;
                size = 18;
                break;
            case SUBTITLE:
                ink = INK;
                fill = PALE;
                size = 11;
                break;
            case HERO:
                ink = NAVY;
                bold = true;
                size = 24;
                grid = true;
                break;
            case SECTION:
                ink = NAVY;
                bold = true;
                size = 13;
                style.setBorderBottom(BorderStyle.MEDIUM);
                style.setBottomBorderColor(IndexedColors.ROYAL_BLUE.getIndex());
                break;
            case HEADER:
                ink = WHITE;
                fill = NAVY;
                bold = true;
                grid = true;
                break;
            case NOTE:
                ink = GREY;
                break;
            case GREEN:
                ink = "14532D";
                fill = "D8F0DF";
                bold = true;
                grid = true;
                break;
            case AMBER:
                ink = "7A4B00";
                fill = "FFEBBD";
                bold = true;
                grid = true;
                break;
            case RED:
                ink = "8F1D1D";
                fill = "F9D5D5";
                bold = true;
                grid = true;
                break;
            case NEUTRAL:
                ink = GREY;
                fill = PALE;
                grid = true;
                break;
            default:
                break;
        }
        style.setFont(font(size, bold, false, ink));
        if (fill != null) {
            fill(style, colour(fill));
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        if (grid) {
            // borders take the colours of the standard palette only, in every POI version both platforms have
            short line = IndexedColors.GREY_25_PERCENT.getIndex();
            style.setBorderTop(BorderStyle.THIN);
            style.setTopBorderColor(line);
            style.setBorderBottom(BorderStyle.THIN);
            style.setBottomBorderColor(line);
            style.setBorderLeft(BorderStyle.THIN);
            style.setLeftBorderColor(line);
            style.setBorderRight(BorderStyle.THIN);
            style.setRightBorderColor(line);
        }
        styles.put(key, style);
        return style;
    }

    /**
     * Gives a style a colour of its own. Only the XSSF style takes one in the POI of AEM 6.5 as well as in newer ones, and
     * naming that class needs POI parts the API jar of Cloud Service does not hold: so the method is looked up on the style.
     */
    private static void fill(CellStyle style, XSSFColor colour) {
        try {
            style.getClass().getMethod("setFillForegroundColor", XSSFColor.class).invoke(style, colour);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("This version of Apache POI cannot colour a cell", e);
        }
    }

    private XSSFColor colour(String hex) {
        ExtendedColor colour = workbook.getCreationHelper().createExtendedColor();
        int rgb = Integer.parseInt(hex, 16);
        colour.setRGB(new byte[] {(byte) (rgb >> 16), (byte) (rgb >> 8), (byte) rgb});
        return (XSSFColor) colour;
    }

    private XSSFFont font(int size, boolean bold, boolean underlined, String ink) {
        String key = size + " " + bold + " " + underlined + " " + ink;
        XSSFFont font = fonts.get(key);
        if (font == null) {
            font = (XSSFFont) workbook.createFont();
            font.setFontName("Calibri");
            font.setFontHeightInPoints((short) size);
            font.setBold(bold);
            if (underlined) {
                font.setUnderline(org.apache.poi.ss.usermodel.Font.U_SINGLE);
            }
            font.setColor(colour(ink));
            fonts.put(key, font);
        }
        return font;
    }
}
