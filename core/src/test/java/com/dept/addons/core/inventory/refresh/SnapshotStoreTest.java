package com.dept.addons.core.inventory.refresh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.inventory.snapshot.ComponentEntry;
import com.dept.addons.core.inventory.snapshot.ProjectStatus;
import com.dept.addons.core.inventory.snapshot.SnapshotBuilder;
import com.dept.addons.core.inventory.snapshot.SnapshotFiles;
import com.dept.addons.core.inventory.snapshot.SnapshotInput;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class SnapshotStoreTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_MOCK);

    private static SnapshotFiles snapshot(String title) {
        ComponentEntry e = ComponentEntry.builder("acme", "content/hero", "acme/components/content/hero").title(title).build();
        return SnapshotBuilder.build(new SnapshotInput(Instant.parse("2026-11-22T10:00:00Z"), "0.1.0", "L", "d", "published", "h",
                Collections.singletonList(new ProjectStatus("acme", ProjectStatus.State.OK, 1, "", "/content/dam/acme/catalog")), Arrays.asList(e)));
    }

    private org.apache.sling.api.resource.ResourceResolver resolver;

    private org.apache.sling.api.resource.ResourceResolver resolver() {
        if (resolver == null) {
            resolver = com.dept.addons.core.support.TestAem.resolverWithAssetWrites(context);
        }
        return resolver;
    }

    private List<String> names() {
        List<String> out = new ArrayList<String>();
        for (org.apache.sling.api.resource.Resource r : context.resourceResolver().getResource(SnapshotStore.ROOT).getChildren()) {
            out.add(r.getName());
        }
        return out;
    }

    @Test
    void theFirstSnapshotWritesDataFilesThenTheManifest() throws Exception {
        SnapshotFiles f = snapshot("Hero");
        List<String> written = SnapshotStore.write(resolver(), f, paths -> { });
        assertEquals(f.dataFiles().size() + 1, written.size());
        assertEquals(SnapshotStore.ROOT + "/" + SnapshotStore.MANIFEST, written.get(written.size() - 1), "the manifest is written last");
        assertEquals(new String(f.manifest(), StandardCharsets.UTF_8), SnapshotStore.read(resolver(), SnapshotStore.ROOT + "/" + SnapshotStore.MANIFEST));
        assertEquals(f.dataFiles().keySet(), SnapshotStore.currentNames(resolver()));
        assertNull(context.resourceResolver().getResource(SnapshotStore.ROOT + "/" + SnapshotStore.PREVIOUS), "there is no previous manifest yet");
    }

    @Test
    void writingTheSameSnapshotAgainWritesOnlyTheManifest() throws Exception {
        SnapshotFiles f = snapshot("Hero");
        SnapshotStore.write(resolver(), f, paths -> { });
        List<String> again = SnapshotStore.write(resolver(), f, paths -> { });
        assertEquals(Collections.singletonList(SnapshotStore.ROOT + "/" + SnapshotStore.MANIFEST), again);
    }

    @Test
    void aNewSnapshotKeepsThePreviousGenerationAndDropsOlderOnes() throws Exception {
        SnapshotFiles first = snapshot("One");
        SnapshotFiles second = snapshot("Two");
        SnapshotFiles third = snapshot("Three");
        SnapshotStore.write(resolver(), first, paths -> { });
        SnapshotStore.write(resolver(), second, paths -> { });
        assertEquals(new String(first.manifest(), StandardCharsets.UTF_8),
                SnapshotStore.read(resolver(), SnapshotStore.ROOT + "/" + SnapshotStore.PREVIOUS));
        for (String n : first.dataFiles().keySet()) {
            assertTrue(names().contains(n), "the previous generation is kept: " + n);
        }
        final List<List<String>> retired = new ArrayList<List<String>>();
        SnapshotStore.write(resolver(), third, paths -> retired.add(new ArrayList<String>(paths)));
        for (String n : first.dataFiles().keySet()) {
            assertTrue(!names().contains(n) || second.dataFiles().containsKey(n) || third.dataFiles().containsKey(n), "an older generation is deleted: " + n);
        }
        assertEquals(1, retired.size(), "all old files are handed over in one call, before they are deleted");
        assertTrue(retired.get(0).size() >= 1);
        for (String n : second.dataFiles().keySet()) {
            assertTrue(names().contains(n), "the generation before this one is kept: " + n);
        }
        Set<String> current = SnapshotStore.currentNames(resolver());
        assertEquals(third.dataFiles().keySet(), current);
    }

    @Test
    void nothingIsRetiredWhenNothingIsOld() throws Exception {
        final int[] calls = {0};
        SnapshotStore.write(resolver(), snapshot("Hero"), paths -> calls[0]++);
        assertEquals(0, calls[0]);
    }

    @Test
    void readingAnUnknownFileGivesNull() {
        assertNull(SnapshotStore.read(resolver(), SnapshotStore.ROOT + "/nope.json"));
        assertNotNull(SnapshotStore.ROOT);
    }
}
