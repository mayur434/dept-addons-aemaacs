package com.dept.addons.core.audit.report;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Turns a report into a file: a workbook, or a ZIP of CSV files when the server cannot provide Apache POI. */
final class ReportFiles {

    static final String XLSX_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    static final String ZIP_TYPE = "application/zip";
    /** Temporary files of the audit start with this, so that leftovers can be recognised. */
    static final String TEMPORARY = "dept-addons-audit-";

    private static final Logger LOG = LoggerFactory.getLogger(ReportFiles.class);

    /** A finished temporary file; {@link #delete()} it when it has been stored. */
    static final class Written {
        final File file;
        final String extension;
        final String mimeType;

        private Written(File file, String extension, String mimeType) {
            this.file = file;
            this.extension = extension;
            this.mimeType = mimeType;
        }

        void delete() {
            ReportFiles.delete(file);
        }
    }

    private ReportFiles() {
    }

    static Written write(ReportBook book, ExcelLimits limits, BooleanSupplier stop) throws IOException {
        try {
            File file = File.createTempFile(TEMPORARY, ".xlsx");
            boolean done = false;
            try (OutputStream out = new FileOutputStream(file)) {
                XlsxWriter.write(book, out, limits, stop);
                done = true;
            } finally {
                if (!done) {
                    delete(file);
                }
            }
            return new Written(file, ".xlsx", XLSX_TYPE);
        } catch (LinkageError e) {
            // POI is provided by AEM and its import is optional: without it, or with one that does not fit, there is still a report
            LOG.warn("Apache POI cannot be used here; the {} is written as CSV files", book.title, e);
        }
        File file = File.createTempFile(TEMPORARY, ".zip");
        boolean done = false;
        try (OutputStream out = new FileOutputStream(file)) {
            CsvWriter.write(book, out, stop);
            done = true;
        } finally {
            if (!done) {
                delete(file);
            }
        }
        return new Written(file, ".zip", ZIP_TYPE);
    }

    private static void delete(File file) {
        if (file.exists() && !file.delete()) {
            LOG.warn("The temporary file {} could not be removed", file);
        }
    }
}
