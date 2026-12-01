package com.dept.addons.core.audit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.summary.SampleResult;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;

class CsvFallbackTest {

    private static final Instant NOW = Instant.parse("2026-11-30T11:00:00Z");

    /**
     * What a server without Apache POI looks like to the report package: its classes are loaded again, by a loader that
     * finds no {@code org.apache.poi} class.
     */
    private static final class WithoutPoi extends ClassLoader {
        private WithoutPoi() {
            super(CsvFallbackTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("org.apache.poi.")) {
                throw new ClassNotFoundException(name);
            }
            if (!name.startsWith("com.dept.addons.core.audit.report.")) {
                return super.loadClass(name, resolve);
            }
            Class<?> loaded = findLoadedClass(name);
            if (loaded != null) {
                return loaded;
            }
            try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                if (in == null) {
                    throw new ClassNotFoundException(name);
                }
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int read = in.read(buffer); read > 0; read = in.read(buffer)) {
                    bytes.write(buffer, 0, read);
                }
                return defineClass(name, bytes.toByteArray(), 0, bytes.size());
            } catch (IOException e) {
                throw new ClassNotFoundException(name, e);
            }
        }
    }

    /** Run inside the loader without POI: writes the sample report and says which file came out. */
    public static final class Probe implements java.util.concurrent.Callable<String[]> {
        @Override
        public String[] call() throws Exception {
            ReportFiles.Written written = ReportFiles.write(
                    book(SampleResult.complete()), ExcelLimits.DEFAULTS, () -> false);
            return new String[] {written.file.getAbsolutePath(), written.extension, written.mimeType};
        }
    }

    @Test
    void withoutPoiTheReportIsAZipOfCsvFilesWithASummary() throws Exception {
        @SuppressWarnings("unchecked")
        java.util.concurrent.Callable<String[]> probe = (java.util.concurrent.Callable<String[]>) new WithoutPoi()
                .loadClass(Probe.class.getName()).getConstructor().newInstance();

        String[] written = probe.call();

        File file = new File(written[0]);
        try {
            assertEquals(".zip", written[1]);
            assertEquals("application/zip", written[2]);
            assertTrue(file.getName().startsWith("dept-addons-audit-"));
            Map<String, String> files = unzip(file);
            List<String> names = new ArrayList<String>(files.keySet());
            Collections.sort(names);
            assertEquals(java.util.Arrays.asList("Component usage.csv", "Components.csv", "Duplicates.csv",
                    "Experience Fragments.csv", "Issues.csv", "Metrics.csv", "Pages.csv", "Sites.csv", "Templates.csv",
                    "Use across projects.csv", "summary.md"), names);
            String summary = files.get("summary.md");
            assertTrue(summary.contains("Content read on 30 November 2026, 10:15 UTC"), summary);
            assertTrue(summary.contains("What needs attention"));
            assertTrue(summary.contains("Pages by template: 7 on the templates below"), summary);
            assertTrue(summary.contains("Pages.csv: 9 rows."), summary);
            assertTrue(files.get("Pages.csv").contains("\"2026-10-12 08:30 UTC\""), files.get("Pages.csv"));
            assertTrue(files.get("Metrics.csv").contains("\"25%\""), files.get("Metrics.csv"));
        } finally {
            assertTrue(file.delete());
        }
    }

    @Test
    void theExcelWriterItselfCannotLoadThere() throws Exception {
        Class<?> writer = new WithoutPoi().loadClass("com.dept.addons.core.audit.report.XlsxWriter");
        assertThrows(NoClassDefFoundError.class, () -> writer.getDeclaredMethods());
    }

    @Test
    void textThatASpreadsheetWouldRunIsEscaped() throws IOException {
        AuditResult result = SampleResult.complete();
        result.components.components.get(0).title = "=HYPERLINK(\"http://example.invalid\")";
        result.components.components.get(1).title = "+1";
        result.components.components.get(2).title = "-1";
        result.components.components.get(3).title = "@cmd";
        result.components.components.get(4).title = "\t=1";
        result.components.components.get(5).title = "\r\nx";
        result.components.components.get(6).title = "  =2";
        result.components.components.get(7).title = "a;=3";
        result.components.components.get(8).title = "＝4";

        String inventory = written(result).get("Components.csv");

        assertTrue(inventory.contains("\"'=HYPERLINK(\"\"http://example.invalid\"\")\""), inventory);
        assertTrue(inventory.contains("\"'+1\""));
        assertTrue(inventory.contains("\"'-1\""));
        assertTrue(inventory.contains("\"'@cmd\""));
        assertTrue(inventory.contains("\"'\t'=1\""));
        assertTrue(inventory.contains("\"'\r\nx\""));
        assertTrue(inventory.contains("\"'  =2\""));
        assertTrue(inventory.contains("\"a;'=3\""));
        assertTrue(inventory.contains("\"'＝4\""));
        assertFalse(java.util.regex.Pattern.compile("(^|,)\"?[=+@-]", java.util.regex.Pattern.MULTILINE).matcher(inventory).find());
    }

    @Test
    void textInTheSummaryCannotAddMarkup() throws IOException {
        AuditResult result = SampleResult.complete();
        result.warnings.add("<script>alert(1)</script> [link](http://example.invalid)\n# heading");

        String summary = written(result).get("summary.md");

        assertFalse(summary.contains("<script>"));
        assertTrue(summary.contains("\\<script\\>"));
        assertTrue(summary.contains("\\[link\\]"));
        assertFalse(summary.contains("\n# heading"));
    }

    @Test
    void aStopBetweenTwoSheetsLeavesNoFileBehind() {
        int before = temporaryFiles();
        int[] asked = {0};
        assertThrows(Stopped.class, () -> ReportFiles.write(book(SampleResult.complete()),
                ExcelLimits.DEFAULTS, () -> ++asked[0] > 3));
        assertEquals(4, asked[0]);
        assertEquals(before, temporaryFiles());
    }

    private static ReportBook book(AuditResult result) {
        return AuditWorkbook.of(result, com.dept.addons.core.audit.summary.SummaryCalculator.calculate("r", result, null), NOW);
    }

    private static int temporaryFiles() {
        String[] files = new File(System.getProperty("java.io.tmpdir")).list((dir, name) -> name.startsWith("dept-addons-audit-"));
        return files == null ? 0 : files.length;
    }

    private static Map<String, String> written(AuditResult result) throws IOException {
        File file = File.createTempFile("csv-test", ".zip");
        try {
            try (java.io.OutputStream out = new java.io.FileOutputStream(file)) {
                CsvWriter.write(book(result), out, () -> false);
            }
            return unzip(file);
        } finally {
            assertTrue(file.delete());
        }
    }

    private static Map<String, String> unzip(File file) throws IOException {
        Map<String, String> files = new LinkedHashMap<String, String>();
        try (ZipFile zip = new ZipFile(file, StandardCharsets.UTF_8)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (InputStream in = zip.getInputStream(entry)) {
                    byte[] buffer = new byte[4096];
                    for (int read = in.read(buffer); read > 0; read = in.read(buffer)) {
                        bytes.write(buffer, 0, read);
                    }
                }
                files.put(entry.getName(), new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            }
        }
        return files;
    }
}
