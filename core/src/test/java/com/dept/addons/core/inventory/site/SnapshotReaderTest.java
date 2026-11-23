package com.dept.addons.core.inventory.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.inventory.refresh.SnapshotStore;
import com.dept.addons.core.inventory.snapshot.SnapshotFiles;
import com.dept.addons.core.support.SampleSnapshot;
import com.dept.addons.core.support.TestAem;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class SnapshotReaderTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_MOCK);
    private final SnapshotReader reader = new SnapshotReader();

    private void write(SnapshotFiles f) throws Exception {
        SnapshotStore.write(TestAem.resolverWithAssetWrites(context), f, paths -> { });
    }

    private void put(String name, String text) {
        context.create().asset(SnapshotStore.ROOT + "/" + name, new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), "application/json");
    }

    @Test
    void readsBackWhatTheBuilderWrote() throws Exception {
        write(SampleSnapshot.snapshot("Hero"));
        SnapshotReader.Result r = reader.read(context.resourceResolver());
        assertNull(r.problem);
        SnapshotData d = r.data;
        assertEquals("1.0", d.manifest.schemaVersion);
        assertEquals("Acme Library", d.manifest.library.title);
        assertEquals("/content/dam/acme/catalog", d.project("acme").assetRoot);
        assertEquals(1, d.rows.size());
        SnapshotData.Row row = d.rows.get(0);
        assertEquals("acme:content/hero", row.key);
        assertEquals("Hero", row.title);
        assertEquals("content", row.categoryKey);
        assertEquals("A", row.qualityGrade);
        assertEquals(2, row.usageCount);
        assertEquals(1_760_000_000_000L, row.updatedAt);
        SnapshotData.Detail detail = d.detailOf(row);
        assertEquals("2.1.0", detail.version);
        assertEquals(Arrays.asList("hero"), detail.tags);
        assertEquals("./title", detail.dialog.get(0).name);
        assertEquals("granite/ui/x/textfield", detail.dialog.get(0).type);
        assertTrue(detail.dialog.get(0).required);
        assertTrue(detail.hasEditConfig);
    }

    @Test
    void theUsageOfOneComponentIsReadFromItsProjectsFile() throws Exception {
        write(SampleSnapshot.snapshot("Hero"));
        SnapshotData d = reader.read(context.resourceResolver()).data;
        SnapshotData.Usage u = reader.usage(context.resourceResolver(), d, d.rows.get(0));
        assertEquals(2, u.total);
        assertEquals("/content/acme/en", u.pages.get(0).path);
        assertEquals("Home", u.pages.get(0).title);
    }

    @Test
    void aComponentWithoutUsageGetsAnEmptyOne() throws Exception {
        write(SampleSnapshot.snapshot("Hero"));
        SnapshotData d = reader.read(context.resourceResolver()).data;
        SnapshotData.Row other = new SnapshotData.Row();
        other.project = "nowhere";
        other.key = "nowhere:x";
        assertEquals(0, reader.usage(context.resourceResolver(), d, other).total);
    }

    @Test
    void noManifestMeansNotGeneratedYet() {
        SnapshotReader.Result r = reader.read(context.resourceResolver());
        assertNull(r.data);
        assertTrue(r.problem.contains("not been generated"), r.problem);
    }

    @Test
    void aDamagedManifestIsReportedNotThrown() {
        put(SnapshotStore.MANIFEST, "{not json");
        SnapshotReader.Result r = reader.read(context.resourceResolver());
        assertNull(r.data);
        assertNotNull(r.problem);
        put(SnapshotStore.MANIFEST, "[]");
        assertNotNull(new SnapshotReader().read(context.resourceResolver()).problem);
    }

    @Test
    void aNewerMajorVersionIsRefusedAndANewerMinorIsAccepted() throws Exception {
        write(SampleSnapshot.snapshot("Hero"));
        String manifest = SnapshotStore.read(context.resourceResolver(), SnapshotStore.ROOT + "/" + SnapshotStore.MANIFEST);
        put(SnapshotStore.MANIFEST, manifest.replace("\"schemaVersion\":\"1.0\"", "\"schemaVersion\":\"2.0\""));
        SnapshotReader.Result newer = new SnapshotReader().read(context.resourceResolver());
        assertNull(newer.data);
        assertTrue(newer.problem.contains("newer format"), newer.problem);
        put(SnapshotStore.MANIFEST, manifest.replace("\"schemaVersion\":\"1.0\"", "\"schemaVersion\":\"1.7\"").replace("\"settingsHash\"", "\"somethingNew\":1,\"settingsHash\""));
        assertNull(new SnapshotReader().read(context.resourceResolver()).problem, "a minor version only adds fields");
    }

    @Test
    void aMissingDataFileIsReported() throws Exception {
        SnapshotFiles f = SampleSnapshot.snapshot("Hero");
        write(f);
        context.resourceResolver().delete(context.resourceResolver().getResource(SnapshotStore.ROOT + "/" + f.dataFiles().keySet().iterator().next()));
        SnapshotReader.Result r = new SnapshotReader().read(context.resourceResolver());
        assertNull(r.data);
        assertTrue(r.problem.contains("missing"), r.problem);
    }

    @Test
    void theSameFilesAreParsedOnceAndANewSnapshotIsReadAfresh() throws Exception {
        write(SampleSnapshot.snapshot("One"));
        SnapshotData first = reader.read(context.resourceResolver()).data;
        assertSame(first, reader.read(context.resourceResolver()).data, "the same file names mean the same data");
        write(SampleSnapshot.snapshot("Two"));
        SnapshotData second = reader.read(context.resourceResolver()).data;
        assertNotSame(first, second);
        assertEquals("Two", second.rows.get(0).title);
    }

    @Test
    void majorVersionParsing() {
        assertEquals(1, SnapshotReader.majorOf("1.0"));
        assertEquals(12, SnapshotReader.majorOf("12.3"));
        assertEquals(-1, SnapshotReader.majorOf(""));
        assertEquals(-1, SnapshotReader.majorOf("x.y"));
    }
}
