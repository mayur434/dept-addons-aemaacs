package com.dept.componentcatalog.core.platform;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.jar.Manifest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Guards the bundle manifest that bnd generates, because the problems it prevents only show up at deployment on the
 * other platform: the bundle silently fails to resolve even though everything compiled.
 */
class ManifestCompatibilityTest {

    private static String requireCapability;
    private static String importPackage;

    @BeforeAll
    static void readManifest() throws IOException {
        File file = new File("target/classes/META-INF/MANIFEST.MF");
        assertTrue(file.isFile(), "bnd has not produced " + file + " (run through Maven, after process-classes)");
        InputStream in = new FileInputStream(file);
        try {
            Manifest manifest = new Manifest(in);
            requireCapability = valueOf(manifest, "Require-Capability");
            importPackage = valueOf(manifest, "Import-Package");
        } finally {
            in.close();
        }
    }

    private static String valueOf(Manifest manifest, String name) {
        String value = manifest.getMainAttributes().getValue(name);
        return value == null ? "" : value;
    }

    @Test
    void doesNotRequireADeclarativeServicesRuntimeNewerThan13() {
        Matcher m = Pattern.compile("osgi\\.extender=osgi\\.component\\)\\(version>=(\\d+)\\.(\\d+)").matcher(requireCapability);
        while (m.find()) {
            int major = Integer.parseInt(m.group(1));
            int minor = Integer.parseInt(m.group(2));
            assertTrue(major == 1 && minor <= 3,
                    "bundle requires DS " + major + "." + minor + "; AEM 6.5's SCR may be older. Keep the OSGi annotations at R6 (DS 1.3).");
        }
    }

    @Test
    void doesNotRequireANewerJavaThanEight() {
        Matcher m = Pattern.compile("osgi\\.ee=JavaSE\\)\\(version=([0-9.]+)").matcher(requireCapability);
        while (m.find()) {
            assertEquals("1.8", m.group(1), "bytecode must stay Java 8 so the bundle resolves on Java 8 runtimes");
        }
    }

    @Test
    void doesNotImportJakartaPackages() {
        assertFalse(importPackage.contains("jakarta."),
                "AEM 6.5 and Cloud Service still use javax.* in their Sling API; a jakarta import will not resolve there");
    }

    @Test
    void doesNotImportPackagesTheOldest65ApiLacks() {
        assertFalse(importPackage.contains("org.apache.sling.api.request.builder"),
                "org.apache.sling.api.request.builder is not exported by AEM 6.5.0");
    }
}
