package com.dept.addons.core.audit.report;

import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** Writes a report and opens it again, as a spreadsheet program would. */
final class Workbooks {

    private Workbooks() {
    }

    static Workbook write(ReportBook book, ExcelLimits limits) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        XlsxWriter.write(book, bytes, limits, () -> false);
        return new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray()));
    }

    static Workbook write(ReportBook book) throws IOException {
        return write(book, ExcelLimits.DEFAULTS);
    }

    static List<String> sheets(Workbook workbook) {
        List<String> names = new ArrayList<String>();
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            names.add(workbook.getSheetName(i));
        }
        return names;
    }

    /**
     * The cell as text; "" for none. A date is its serial number. A formula cell fails the
     * test: a report never holds one.
     */
    static String text(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return "";
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            double value = cell.getNumericCellValue();
            return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value);
        }
        if (cell.getCellType() != CellType.STRING) {
            fail("A cell of type " + cell.getCellType() + " at " + cell.getAddress() + " of " + cell.getSheet().getSheetName());
        }
        return cell.getStringCellValue();
    }

    static List<String> values(Row row) {
        List<String> values = new ArrayList<String>();
        if (row != null) {
            for (int c = 0; c < row.getLastCellNum(); c++) {
                values.add(text(row.getCell(c)));
            }
        }
        return values;
    }

    /** Every non-empty text of the whole workbook, each cell checked not to be a formula. */
    static List<String> allText(Workbook workbook) {
        List<String> all = new ArrayList<String>();
        for (Sheet sheet : workbook) {
            for (Row row : sheet) {
                for (Cell cell : row) {
                    String text = text(cell);
                    if (!text.isEmpty()) {
                        all.add(text);
                    }
                }
            }
        }
        return all;
    }

    static Row row(Sheet sheet, String key) {
        for (Row row : sheet) {
            if (key.equals(text(row.getCell(0)))) {
                return row;
            }
        }
        return fail("No row " + key + " on " + sheet.getSheetName());
    }
}
