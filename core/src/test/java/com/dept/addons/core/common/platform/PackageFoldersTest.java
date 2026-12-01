package com.dept.addons.core.common.platform;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * A folder a content package leads through, but does not own, is created on an instance that lacks it. Without a definition
 * of its own it becomes an {@code nt:folder} on some AEM versions, which rejects {@code nt:unstructured} children, and the
 * package does not install.
 */
class PackageFoldersTest {

    private static final Pattern FILTER_ROOT = Pattern.compile("<filter\\s+root=\"/([^\"]+)\"");
    private static final Pattern TYPE = Pattern.compile("jcr:primaryType=\"([^\"]+)\"");

    @Test
    void everyFolderAbovePackageContentSaysItIsASlingFolder() throws IOException {
        List<String> wrong = new ArrayList<String>();
        int checked = 0;
        for (String module : new String[] {"ui.apps", "ui.config", "ui.content"}) {
            Path source = Paths.get("..", module, "src", "main", "content");
            Matcher root = FILTER_ROOT.matcher(read(source.resolve("META-INF/vault/filter.xml")));
            while (root.find()) {
                String[] names = root.group(1).split("/");
                // /apps, /conf and /oak:index exist on every instance
                if (names[0].startsWith("oak:")) {
                    continue;
                }
                Path folder = source.resolve("jcr_root").resolve(names[0]);
                for (int i = 1; i < names.length - 1; i++) {
                    folder = folder.resolve(names[i]);
                    checked++;
                    if (!"sling:Folder".equals(type(folder))) {
                        wrong.add(module + ": " + folder);
                    }
                }
            }
        }
        assertTrue(checked > 0);
        assertTrue(wrong.isEmpty(), "give these folders a .content.xml with sling:Folder: " + wrong);
    }

    /** The one node added to a folder of AEM's own: it must be accepted by an nt:folder parent too. */
    @Test
    void theToolsMenuEntryCanSitInAnyKindOfFolder() throws IOException {
        assertTrue("sling:Folder".equals(type(Paths.get("..", "ui.apps", "src", "main", "content", "jcr_root", "apps", "cq",
                "core", "content", "nav", "tools", "dept-addons"))));
    }

    private static String type(Path folder) throws IOException {
        Path definition = folder.resolve(".content.xml");
        if (!Files.exists(definition)) {
            return null;
        }
        Matcher type = TYPE.matcher(read(definition));
        return type.find() ? type.group(1) : null;
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
