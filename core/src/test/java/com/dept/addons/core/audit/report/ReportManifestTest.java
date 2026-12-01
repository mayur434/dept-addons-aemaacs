package com.dept.addons.core.audit.report;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Apache POI comes from the instance: imported optionally, in a range both platforms satisfy, and never embedded. */
class ReportManifestTest {

    @Test
    void poiIsAnOptionalImportThatBothPlatformsSatisfy() throws IOException {
        try (InputStream in = new FileInputStream("target/classes/META-INF/MANIFEST.MF")) {
            Manifest manifest = new Manifest(in);
            String imports = manifest.getMainAttributes().getValue("Import-Package");
            Matcher m = Pattern.compile("(org\\.apache\\.poi[a-z0-9.]*)((?:;[a-z.-]+:?=(?:\"[^\"]*\"|[^,;]+))*)").matcher(imports);
            List<String> packages = new ArrayList<String>();
            while (m.find()) {
                packages.add(m.group(1));
                // both platforms export these packages as 3.0.0
                assertTrue(m.group(2).contains("version=\"[2.0,6)\""), m.group());
                assertTrue(m.group(2).contains("resolution:=optional"), m.group());
            }
            assertTrue(packages.contains("org.apache.poi.xssf.streaming"), imports);
            assertFalse(imports.contains("org.openxmlformats"), imports);
            String exports = manifest.getMainAttributes().getValue("Export-Package");
            assertFalse(exports.contains("poi"), exports);
        }
        assertFalse(new java.io.File("target/classes/org/apache/poi").exists());
    }

    @Test
    void onlyTheExcelWriterUsesPoi() throws IOException {
        java.nio.file.Path sources = java.nio.file.Paths.get("src/main/java");
        try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(sources)) {
            walk.filter(java.nio.file.Files::isRegularFile).forEach(file -> {
                try {
                    if (new String(java.nio.file.Files.readAllBytes(file), "UTF-8").contains("import org.apache.poi")) {
                        assertTrue(file.endsWith("XlsxWriter.java"), file.toString());
                    }
                } catch (IOException e) {
                    throw new AssertionError(e);
                }
            });
        }
    }
}
