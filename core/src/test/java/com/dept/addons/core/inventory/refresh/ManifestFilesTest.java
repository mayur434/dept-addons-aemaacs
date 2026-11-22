package com.dept.addons.core.inventory.refresh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.inventory.scan.MemNode;
import com.dept.addons.core.inventory.scan.MemRepo;
import com.dept.addons.core.inventory.snapshot.ComponentEntry;
import com.dept.addons.core.inventory.snapshot.PageRef;
import com.dept.addons.core.inventory.snapshot.ProjectStatus;
import com.dept.addons.core.inventory.snapshot.SnapshotBuilder;
import com.dept.addons.core.inventory.snapshot.SnapshotFiles;
import com.dept.addons.core.inventory.snapshot.SnapshotInput;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

class ManifestFilesTest {

    @Test
    void readsExactlyTheDataFilesTheBuilderWrote() {
        ComponentEntry e = ComponentEntry.builder("acme", "content/hero", "acme/components/content/hero")
                .usage(1, Collections.singletonList(new PageRef("/content/acme/en", "Home"))).build();
        SnapshotFiles f = SnapshotBuilder.build(new SnapshotInput(Instant.parse("2026-11-22T10:00:00Z"), "0.1.0", "aemaacs", "L", "d", "published", "h",
                Collections.singletonList(new ProjectStatus("acme", ProjectStatus.State.OK, 1, "", "/content/dam/acme/catalog")), Arrays.asList(e)));
        assertEquals(f.dataFiles().keySet(), ManifestFiles.namesIn(new String(f.manifest(), StandardCharsets.UTF_8)));
        assertEquals(3, f.dataFiles().size());
    }

    @Test
    void missingOrDamagedManifestsGiveNoNames() {
        for (String text : new String[] {null, "", "not json", "[]", "{}", "{\"files\":5}", "{\"files\":{}}"}) {
            assertTrue(ManifestFiles.namesIn(text).isEmpty() || text.equals("{\"files\":5}") && ManifestFiles.namesIn(text).isEmpty(), String.valueOf(text));
        }
        assertEquals(new HashSet<String>(), ManifestFiles.namesIn(null));
        assertNotNullRepo();
    }

    private static void assertNotNullRepo() {
        // keeps the test fixtures (MemNode, MemRepo) linked into this package's compile for the compiler's benefit
        new MemRepo().with(new MemNode("/x", "nt:folder"));
    }
}
