package com.dept.addons.core.audit.report;

import static com.dept.addons.core.audit.report.Reconciliation.table;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.PublishStatus;
import com.dept.addons.core.audit.summary.BusinessSummary;
import com.dept.addons.core.audit.summary.SampleResult;
import com.dept.addons.core.audit.summary.SummaryCalculator;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.junit.jupiter.api.Test;

class AuditWorkbookTest {

    private static final Instant NOW = Instant.parse("2026-11-30T11:00:00Z");
    private static final List<String> ALL = Arrays.asList("Overview", "Metrics", "Sites", "Components", "Component usage",
            "Pages", "Templates", "Experience Fragments", "Duplicates", "Issues");

    private static ReportBook book(AuditResult result) {
        return AuditWorkbook.of(result, SummaryCalculator.calculate(result.runId, result, null), NOW);
    }

    private static Workbook workbook(AuditResult result) throws IOException {
        return Workbooks.write(book(result));
    }

    @Test
    void aCompleteRunHasEverySheetInOrder() throws IOException {
        try (Workbook book = workbook(RichResult.complete())) {
            assertEquals(ALL, Workbooks.sheets(book));
            assertEquals(0, book.getActiveSheetIndex());
        }
    }

    @Test
    void everyTableIsFrozenFilterableAndPrintsOnLandscapePagesWithItsHeadings() throws IOException {
        try (Workbook book = workbook(RichResult.complete())) {
            for (Sheet sheet : book) {
                String name = sheet.getSheetName();
                assertTrue(sheet.getPrintSetup().getLandscape(), name);
                assertTrue(sheet.getFitToPage(), name);
                assertEquals(1, sheet.getPrintSetup().getFitWidth(), name);
                assertEquals(0, sheet.getPrintSetup().getFitHeight(), name);
                assertFalse(sheet.isDisplayGridlines(), name);
                assertNotNull(sheet.getActiveCell(), name);
                if ("Overview".equals(name)) {
                    continue;
                }
                int header = sheet.getPaneInformation().getHorizontalSplitPosition() - 1;
                assertTrue(header > 0, name);
                assertEquals(header, sheet.getRepeatingRows().getFirstRow(), name);
                assertEquals(header + 1, sheet.getActiveCell().getRow(), name);
                String filter = ((XSSFSheet) sheet).getCTWorksheet().getAutoFilter().getRef();
                assertTrue(filter.startsWith("A" + (header + 1) + ":"), name + " " + filter);
                assertTrue(filter.endsWith(String.valueOf(header + 1 + table(book, name).size())), name + " " + filter);
                for (int c = 0; c < sheet.getRow(header).getLastCellNum(); c++) {
                    int width = sheet.getColumnWidth(c) / 256;
                    assertTrue(width >= 6 && width <= 76, name + " column " + c + " is " + width);
                }
            }
        }
    }

    @Test
    void noColumnIsEmptyAndNoCellHoldsADashOrADateAsText() throws IOException {
        Pattern iso = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:.*");
        for (AuditResult result : new AuditResult[] {RichResult.complete(), SampleResult.complete()}) {
            try (Workbook book = workbook(result)) {
                for (int i = 1; i < book.getNumberOfSheets(); i++) {
                    List<Map<String, String>> rows = table(book, book.getSheetName(i));
                    if (rows.isEmpty()) {
                        continue;
                    }
                    for (String heading : rows.get(0).keySet()) {
                        assertTrue(rows.stream().anyMatch(row -> !row.get(heading).isEmpty()),
                                book.getSheetName(i) + " " + heading);
                    }
                }
                for (String text : Workbooks.allText(book)) {
                    assertFalse("—".equals(text) || iso.matcher(text).matches(), text);
                }
            }
        }
    }

    @Test
    void numbersSharesAndDatesHaveTheirOwnCellTypes() throws IOException {
        try (Workbook book = workbook(SampleResult.complete())) {
            Sheet pages = book.getSheet("Pages");
            int header = pages.getPaneInformation().getHorizontalSplitPosition() - 1;
            List<String> headings = Workbooks.values(pages.getRow(header));
            Cell modified = pages.getRow(header + 1).getCell(headings.indexOf("Last modified (UTC)"));
            assertEquals(CellType.NUMERIC, modified.getCellType());
            assertEquals("d mmm yyyy, hh:mm", modified.getCellStyle().getDataFormatString());
            // 12 October 2026, 08:30 UTC, whatever the time zone of the machine
            assertEquals(46307 + 8.5 / 24, modified.getNumericCellValue(), 0.00001);
            Cell instances = pages.getRow(header + 1).getCell(headings.indexOf("Component instances"));
            assertEquals(CellType.NUMERIC, instances.getCellType());
            assertEquals("#,##0", instances.getCellStyle().getDataFormatString());
            Cell share = Workbooks.row(book.getSheet("Metrics"), "Usage").getCell(2);
            assertEquals(CellType.NUMERIC, share.getCellType());
            assertEquals("0%", share.getCellStyle().getDataFormatString());
            assertEquals(0.25, share.getNumericCellValue(), 0.00001);
            assertEquals(CellType.NUMERIC,
                    Workbooks.row(book.getSheet("Overview"), "Content read (UTC)").getCell(1).getCellType());
        }
    }

    @Test
    void everyLinkLeadsToASheetOfTheWorkbook() throws IOException {
        try (Workbook book = workbook(RichResult.complete())) {
            Set<String> reached = new HashSet<String>();
            for (Sheet sheet : book) {
                for (Row row : sheet) {
                    for (Cell cell : row) {
                        if (cell.getHyperlink() != null) {
                            String address = cell.getHyperlink().getAddress();
                            String target = address.substring(1, address.indexOf("'!"));
                            assertNotNull(book.getSheet(target), address);
                            reached.add(target);
                        }
                    }
                }
            }
            assertEquals(new HashSet<String>(ALL.subList(1, ALL.size())), reached);
        }
    }

    @Test
    void noTwoMergedAreasOverlap() throws IOException {
        try (Workbook book = workbook(RichResult.complete())) {
            for (Sheet sheet : book) {
                // fails on an overlap, which a spreadsheet program would report as a damaged file
                ((XSSFSheet) sheet).validateMergedRegions();
            }
        }
    }

    @Test
    void ratingsSayInWordsWhatTheirColourShows() throws IOException {
        try (Workbook book = workbook(SampleResult.complete())) {
            List<String> overall = Reconciliation.overviewRow(book, "Overall health score (0 to 100)");
            assertEquals("53", overall.get(1));
            assertEquals("Needs attention", overall.get(2));
            for (Map<String, String> row : table(book, "Metrics")) {
                assertTrue(Arrays.asList("Red", "Amber", "Green", "For information").contains(row.get("Rating")));
            }
        }
    }

    @Test
    void aPageStatusFilterIsNamedWhereverPagesAreListed() throws IOException {
        AuditResult result = RichResult.complete();
        result.pageStatus = "live";
        result.pages.removeIf(page -> !PublishStatus.isLive(page.status));
        try (Workbook book = workbook(result)) {
            List<String> all = Workbooks.allText(book);
            assertEquals(String.valueOf(result.pages.size()),
                    Reconciliation.overviewRow(book, "Pages (Live pages only)").get(1));
            assertTrue(all.stream().anyMatch(t -> t.startsWith("Live pages only (page status filter): ")), "Pages");
            assertTrue(all.stream().anyMatch(t -> t.contains("Pages listed: live pages only (page status filter).")), "usage");
            assertTrue(all.stream().anyMatch(t -> t.contains("Pages: live pages only (page status filter).")), "Sites");
        }
    }

    @Test
    void aTemplateFilterNeverCallsAnythingUnused() throws IOException {
        AuditResult result = RichResult.complete();
        result.templateFilter.add(result.templates.get(0).path);
        try (Workbook book = workbook(result)) {
            for (String text : Workbooks.allText(book)) {
                assertFalse(text.equals("Unused") || text.equals("Unused components") || text.equals("No pages"), text);
            }
        }
    }

    @Test
    void aCodeOnlyRunLeavesOutTheContentSheetsAndSaysSo() throws IOException {
        AuditResult result = SampleResult.complete();
        result.focus = "code-health";
        result.contentReadAt = "";
        result.usageRead = false;
        result.templatesRead = false;
        result.fragmentsRead = false;
        result.usage.clear();
        result.pages.clear();
        result.unresolvedTypes.clear();
        try (Workbook book = workbook(result)) {
            assertEquals(Arrays.asList("Overview", "Metrics", "Components", "Duplicates", "Issues"), Workbooks.sheets(book));
            assertFalse(table(book, "Components").get(0).containsKey("Usage"));
            assertFalse(table(book, "Duplicates").get(0).containsKey("Instances"));
            List<String> all = Workbooks.allText(book);
            assertTrue(all.contains("Not included in this audit"));
            assertTrue(all.contains("Pages: pages were not read."));
            assertTrue(all.contains("Sites: no content was read."));
            assertTrue(all.contains("No content was read (component code only)"));
            assertFalse(all.contains("Unused components"));
        }
    }

    @Test
    void aTemplateRunHasNoComponentSheets() throws IOException {
        AuditResult result = SampleResult.complete();
        result.focus = "template-usage";
        result.componentsRead = false;
        result.components = null;
        result.usageRead = false;
        result.fragmentsRead = false;
        result.usage.clear();
        result.unresolvedTypes.clear();
        try (Workbook book = workbook(result)) {
            assertEquals(Arrays.asList("Overview", "Metrics", "Sites", "Pages", "Templates", "Issues"),
                    Workbooks.sheets(book));
            assertFalse(table(book, "Pages").get(0).containsKey("Component instances"));
            assertFalse(Workbooks.allText(book).contains(SampleResult.GONE));
        }
    }

    @Test
    void anEmptyResultStillOpens() throws IOException {
        AuditResult result = new AuditResult();
        result.focus = "complete";
        result.templatesRead = true;
        result.usageRead = true;
        result.fragmentsRead = true;
        try (Workbook book = workbook(result)) {
            assertTrue(Workbooks.allText(book).contains("No pages were found in the selected folders."));
        }
    }

    @Test
    void textThatLooksLikeAFormulaStaysText() throws IOException {
        AuditResult result = SampleResult.complete();
        result.components.components.get(0).title = "=HYPERLINK(\"http://example.invalid\")";
        result.pages.get(0).title = "+SUM(A1)";
        try (Workbook book = workbook(result)) {
            // reading every cell fails on a formula
            List<String> all = Workbooks.allText(book);
            assertTrue(all.contains("=HYPERLINK(\"http://example.invalid\")"));
            assertTrue(all.contains("+SUM(A1)"));
        }
    }

    @Test
    void overlongTextIsCutWithANoteAndForbiddenCharactersAreReplaced() throws IOException {
        AuditResult result = SampleResult.complete();
        result.pages.get(0).title = String.join("", java.util.Collections.nCopies(40000, "x"));
        result.pages.get(1).title = "a\u0001b￿c";
        try (Workbook book = workbook(result)) {
            List<Map<String, String>> pages = table(book, "Pages");
            assertEquals(32767, pages.get(0).get("Page").length());
            assertTrue(pages.get(0).get("Page").endsWith(SafeText.CUT));
            assertEquals("a b c", pages.get(1).get("Page"));
        }
    }

    @Test
    void aLongListInACellSaysHowManyMoreThereAre() {
        List<String> names = new ArrayList<String>();
        for (int i = 0; i < 23; i++) {
            names.add("n" + i);
        }
        assertTrue(DetailSheets.named(names).endsWith("n19 and 3 more"));
    }

    @Test
    void aFullSheetContinuesOnTheNextAndLosesNoRow() throws IOException {
        AuditResult result = SampleResult.complete();
        try (Workbook book = Workbooks.write(book(result), new ExcelLimits(4))) {
            List<String> names = Workbooks.sheets(book);
            assertEquals(names.indexOf("Pages") + 1, names.indexOf("Pages (2)"), names.toString());
            List<String> pages = new ArrayList<String>();
            for (String name : new String[] {"Pages", "Pages (2)", "Pages (3)"}) {
                List<Map<String, String>> rows = table(book, name);
                assertTrue(rows.size() <= 4);
                rows.forEach(row -> pages.add(row.get("Path")));
            }
            assertEquals(result.pages.size(), pages.size());
            assertTrue(Workbooks.allText(book).stream()
                    .anyMatch(t -> t.endsWith("Too long for one sheet: part 2 of 3.")));
        }
    }

    @Test
    void theStopSignalIsAskedWhileALongSheetIsWritten() {
        ReportBook book = book(RichResult.of(1500));
        int[] asked = {0};
        // once for each sheet, and once for every so many rows
        assertThrows(Stopped.class, () -> XlsxWriter.write(book, new ByteArrayOutputStream(), ExcelLimits.DEFAULTS,
                () -> ++asked[0] > book.sheets.size() + 2));
        assertTrue(asked[0] <= book.sheets.size() + 3);
    }

    @Test
    void theTemporaryFilesOfTheStreamingWriterAreRemoved() throws IOException {
        int before = streamingFiles();
        try (Workbook book = workbook(SampleResult.complete())) {
            assertTrue(book.getNumberOfSheets() > 0);
        }
        assertEquals(before, streamingFiles());
    }

    private static int streamingFiles() {
        String[] files = new java.io.File(System.getProperty("java.io.tmpdir"), "poifiles")
                .list((dir, name) -> name.startsWith("poi-sxssf-sheet"));
        return files == null ? 0 : files.length;
    }

    @Test
    void theTrendAppearsWithAnEarlierSummary() throws IOException {
        AuditResult result = SampleResult.complete();
        BusinessSummary previous = SummaryCalculator.calculate("run-1", result, null);
        BusinessSummary summary = SummaryCalculator.calculate("run-2", result, previous);
        try (Workbook book = Workbooks.write(AuditWorkbook.of(result, summary, NOW))) {
            assertEquals("No change", table(book, "Metrics").get(0).get("Change"));
        }
        try (Workbook book = workbook(result)) {
            assertFalse(table(book, "Metrics").get(0).containsKey("Change"));
        }
    }
}
