package com.dept.addons.core.inventory.refresh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.inventory.snapshot.ComponentEntry;
import com.dept.addons.core.inventory.snapshot.PageRef;
import com.dept.addons.core.inventory.snapshot.ProjectStatus;
import com.dept.addons.core.inventory.snapshot.SnapshotBuilder;
import com.dept.addons.core.inventory.snapshot.SnapshotFiles;
import com.dept.addons.core.inventory.snapshot.SnapshotInput;
import com.dept.addons.core.support.TestAem;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class SnapshotStoreTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_MOCK);
    private ResourceResolver resolver;

    private ResourceResolver resolver() {
        if (resolver == null) {
            resolver = TestAem.resolverWithAssetWrites(context);
        }
        return resolver;
    }

    private static ComponentEntry hero(String project, String title) {
        return ComponentEntry.builder(project, "content/hero", project + "/components/content/hero").title(title)
                .usage(1, Arrays.asList(new PageRef("/content/" + project + "/en", "Home"))).build();
    }

    /** One component in each of the given projects. */
    private static SnapshotFiles library(String title, String... projects) {
        List<ProjectStatus> statuses = new ArrayList<ProjectStatus>();
        List<ComponentEntry> comps = new ArrayList<ComponentEntry>();
        for (String p : projects) {
            statuses.add(new ProjectStatus(p, ProjectStatus.State.OK, 1, "", "/content/dam/" + p + "/catalog"));
            comps.add(hero(p, title));
        }
        return SnapshotBuilder.build(new SnapshotInput(Instant.parse("2026-11-22T10:00:00Z"), "0.1.0", "L", "d", "published", "h", statuses, comps));
    }

    private List<String> names() {
        List<String> out = new ArrayList<String>();
        for (Resource r : context.resourceResolver().getResource(SnapshotStore.ROOT).getChildren()) {
            out.add(r.getName());
        }
        return out;
    }

    private String libraryText() {
        return SnapshotStore.read(resolver(), SnapshotStore.ROOT + "/" + SnapshotStore.LIBRARY);
    }

    @Test
    void writesTheUsageFilesFirstAndTheLibraryLast() throws Exception {
        SnapshotFiles f = library("Hero", "acme", "other");
        List<String> written = SnapshotStore.write(resolver(), f, paths -> { });
        assertEquals(3, written.size());
        assertEquals(SnapshotStore.ROOT + "/" + SnapshotStore.LIBRARY, written.get(2), "the library is written last");
        assertEquals(new String(f.library(), StandardCharsets.UTF_8), libraryText());
        assertEquals(Arrays.asList(SnapshotStore.ROOT + "/usage-acme.json", SnapshotStore.ROOT + "/usage-other.json"), SnapshotStore.usagePaths(resolver()));
    }

    @Test
    void theNextRunOverwritesTheSameFilesAndLeavesNoOldGeneration() throws Exception {
        SnapshotStore.write(resolver(), library("One", "acme"), paths -> { });
        SnapshotStore.write(resolver(), library("Second", "acme"), paths -> { });
        assertTrue(libraryText().contains("Second"));
        assertFalse(libraryText().contains("\"One\""));
        assertEquals(Arrays.asList("library.json", "usage-acme.json"), sorted(names()), "no previous manifest, no hash-named files");
    }

    @Test
    void anUnchangedUsageFileIsNotWrittenAgainButTheLibraryAlwaysIs() throws Exception {
        SnapshotStore.write(resolver(), library("Hero", "acme"), paths -> { });
        List<String> again = SnapshotStore.write(resolver(), library("Hero", "acme"), paths -> { });
        assertEquals(Arrays.asList(SnapshotStore.ROOT + "/" + SnapshotStore.LIBRARY), again);
    }

    @Test
    void theUsageFileOfAProjectThatLeftIsTakenOffPublishAndDeleted() throws Exception {
        SnapshotStore.write(resolver(), library("Hero", "acme", "other"), paths -> { });
        final List<List<String>> retired = new ArrayList<List<String>>();
        SnapshotStore.write(resolver(), library("Hero", "acme"), paths -> retired.add(new ArrayList<String>(paths)));
        assertEquals(1, retired.size(), "handed over in one call, before it is deleted");
        assertEquals(Arrays.asList(SnapshotStore.ROOT + "/usage-other.json"), retired.get(0));
        assertEquals(Arrays.asList("library.json", "usage-acme.json"), sorted(names()));
    }

    @Test
    void otherFilesInTheFolderAreNeverDeleted() throws Exception {
        SnapshotStore.write(resolver(), library("Hero", "acme"), paths -> { });
        context.create().asset(SnapshotStore.ROOT + "/notes.txt", new java.io.ByteArrayInputStream("keep".getBytes(StandardCharsets.UTF_8)), "text/plain");
        SnapshotStore.write(resolver(), library("Hero", "acme"), paths -> { });
        assertTrue(names().contains("notes.txt"));
    }

    @Test
    void nothingIsRetiredWhenNothingIsStale() throws Exception {
        final int[] calls = {0};
        SnapshotStore.write(resolver(), library("Hero", "acme"), paths -> calls[0]++);
        assertEquals(0, calls[0]);
    }

    @Test
    void theStampChangesWhenTheLibraryIsReplaced() throws Exception {
        assertNull(SnapshotStore.stamp(resolver(), SnapshotStore.ROOT + "/" + SnapshotStore.LIBRARY));
        SnapshotStore.write(resolver(), library("One", "acme"), paths -> { });
        String first = SnapshotStore.stamp(resolver(), SnapshotStore.ROOT + "/" + SnapshotStore.LIBRARY);
        SnapshotStore.write(resolver(), library("A much longer title", "acme"), paths -> { });
        assertNotEquals(first, SnapshotStore.stamp(resolver(), SnapshotStore.ROOT + "/" + SnapshotStore.LIBRARY));
    }

    @Test
    void readingAnUnknownFileGivesNull() {
        assertNull(SnapshotStore.read(resolver(), SnapshotStore.ROOT + "/nope.json"));
    }

    private static List<String> sorted(List<String> l) {
        List<String> c = new ArrayList<String>(l);
        java.util.Collections.sort(c);
        return c;
    }
}
