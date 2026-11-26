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
        assertEquals("1.1", d.document.schemaVersion);
        assertEquals("Acme Library", d.library().title);
        assertEquals(Arrays.asList("business", "authors", "tech"), d.library().detailSections);
        assertEquals("/content/dam/acme/catalog", d.project("acme").assetRoot);
        assertEquals(1, d.components.size());
        SnapshotData.Component c = d.components.get(0);
        assertEquals("acme:content/hero", c.key);
        assertEquals("Hero", c.title);
        assertEquals("content", c.categoryKey);
        assertEquals("A", c.qualityGrade);
        assertEquals(2, c.usageCount);
        assertEquals(1_760_000_000_000L, c.updatedAt);
        assertEquals("2.1.0", c.version);
        assertEquals(Arrays.asList("hero"), c.tags);
        assertEquals("./title", c.dialog.get(0).name);
        assertEquals("granite/ui/x/textfield", c.dialog.get(0).type);
        assertTrue(c.dialog.get(0).required);
        assertTrue(c.hasEditConfig);
    }

    @Test
    void theUsageOfOneComponentIsReadFromItsProjectsFile() throws Exception {
        write(SampleSnapshot.snapshot("Hero"));
        SnapshotData d = reader.read(context.resourceResolver()).data;
        SnapshotData.Usage u = reader.usage(context.resourceResolver(), d, d.components.get(0));
        assertEquals(2, u.total);
        assertEquals("/content/acme/en", u.pages.get(0).path);
        assertEquals("Home", u.pages.get(0).title);
    }

    @Test
    void aComponentWithoutUsageGetsAnEmptyOne() throws Exception {
        write(SampleSnapshot.snapshot("Hero"));
        SnapshotData d = reader.read(context.resourceResolver()).data;
        SnapshotData.Component other = new SnapshotData.Component();
        other.project = "nowhere";
        other.key = "nowhere:x";
        assertEquals(0, reader.usage(context.resourceResolver(), d, other).total);
    }

    @Test
    void noLibraryFileMeansNotGeneratedYet() {
        SnapshotReader.Result r = reader.read(context.resourceResolver());
        assertNull(r.data);
        assertTrue(r.problem.contains("not been generated"), r.problem);
    }

    @Test
    void aDamagedLibraryIsReportedNotThrown() {
        put(SnapshotStore.LIBRARY, "{not json");
        SnapshotReader.Result r = reader.read(context.resourceResolver());
        assertNull(r.data);
        assertNotNull(r.problem);
        put(SnapshotStore.LIBRARY, "[]");
        assertNotNull(new SnapshotReader().read(context.resourceResolver()).problem);
    }

    @Test
    void aNewerMajorVersionIsRefusedAndANewerMinorIsAccepted() throws Exception {
        write(SampleSnapshot.snapshot("Hero"));
        String library = SnapshotStore.read(context.resourceResolver(), SnapshotStore.ROOT + "/" + SnapshotStore.LIBRARY);
        put(SnapshotStore.LIBRARY, library.replace("\"schemaVersion\":\"1.1\"", "\"schemaVersion\":\"2.0\""));
        SnapshotReader.Result newer = new SnapshotReader().read(context.resourceResolver());
        assertNull(newer.data);
        assertTrue(newer.problem.contains("newer format"), newer.problem);
        put(SnapshotStore.LIBRARY, library.replace("\"schemaVersion\":\"1.1\"", "\"schemaVersion\":\"1.7\"").replace("\"settingsHash\"", "\"somethingNew\":1,\"settingsHash\""));
        assertNull(new SnapshotReader().read(context.resourceResolver()).problem, "a minor version only adds fields");
    }

    @Test
    void aLibraryWrittenWithoutTheSectionsOptionCarriesAllThree() throws Exception {
        write(SampleSnapshot.snapshot("Hero"));
        String library = SnapshotStore.read(context.resourceResolver(), SnapshotStore.ROOT + "/" + SnapshotStore.LIBRARY);
        put(SnapshotStore.LIBRARY, library.replaceAll(",?\"detailSections\":\\[[^\\]]*\\],?", ","));
        SnapshotData d = new SnapshotReader().read(context.resourceResolver()).data;
        assertNotNull(d);
        assertEquals(Arrays.asList("business", "authors", "tech"), d.library().detailSections);
    }

    @Test
    void theSameFileIsParsedOnceAndAReplacedFileIsReadAfresh() throws Exception {
        write(SampleSnapshot.snapshot("One"));
        SnapshotData first = reader.read(context.resourceResolver()).data;
        assertSame(first, reader.read(context.resourceResolver()).data, "the file has not changed");
        write(SampleSnapshot.snapshot("A much longer title"));
        SnapshotData second = reader.read(context.resourceResolver()).data;
        assertNotSame(first, second);
        assertEquals("A much longer title", second.components.get(0).title);
    }

    @Test
    void aParsedLibraryIsTrustedForAtMostFiveMinutes() throws Exception {
        write(SampleSnapshot.snapshot("One"));
        long t0 = 1_000_000L;
        SnapshotData first = reader.read(context.resourceResolver(), t0).data;
        assertSame(first, reader.read(context.resourceResolver(), t0 + SnapshotReader.MAX_AGE_MILLIS - 1).data);
        assertNotSame(first, reader.read(context.resourceResolver(), t0 + SnapshotReader.MAX_AGE_MILLIS).data, "after five minutes the file is read again");
    }

    @Test
    void majorVersionParsing() {
        assertEquals(1, SnapshotReader.majorOf("1.0"));
        assertEquals(12, SnapshotReader.majorOf("12.3"));
        assertEquals(-1, SnapshotReader.majorOf(""));
        assertEquals(-1, SnapshotReader.majorOf("x.y"));
    }
}
