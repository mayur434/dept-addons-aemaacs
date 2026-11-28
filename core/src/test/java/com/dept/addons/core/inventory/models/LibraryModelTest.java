package com.dept.addons.core.inventory.models;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import com.day.cq.replication.Replicator;
import com.dept.addons.core.inventory.refresh.SnapshotStore;
import com.dept.addons.core.inventory.site.SnapshotReader;
import com.dept.addons.core.support.SampleSnapshot;
import com.dept.addons.core.support.TestAem;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class LibraryModelTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_MOCK);

    @BeforeEach
    void setUp() {
        context.addModelsForClasses(LibraryModel.class);
        context.registerService(SnapshotReader.class, new SnapshotReader());
        context.registerService(Replicator.class, mock(Replicator.class));
        context.create().page("/content/dept-addons/library");
        context.currentResource(context.create().resource("/content/dept-addons/library/jcr:content/root/library"));
    }

    private LibraryModel model() {
        LibraryModel m = context.request().adaptTo(LibraryModel.class);
        assertNotNull(m, "the model must adapt from the request");
        return m;
    }

    private JsonObject data(LibraryModel m) {
        return JsonParser.parseString(m.getDataJson()).getAsJsonObject();
    }

    @Test
    void withoutASnapshotThePageSaysSoInsteadOfFailing() {
        LibraryModel m = model();
        assertTrue(m.getProblem().contains("not been generated"), m.getProblem());
        assertEquals(m.getProblem(), data(m).get("problem").getAsString());
        assertEquals("/content/dept-addons/library", m.getPagePath());
    }

    @Test
    void theListingIsEmbeddedAndCarriesNoDetail() throws Exception {
        SnapshotStore.write(TestAem.resolverWithAssetWrites(context), SampleSnapshot.snapshot("Hero"), p -> { });
        context.runMode("publish");
        LibraryModel m = model();
        assertNull(m.getProblem());
        JsonObject d = data(m);
        assertEquals(1, d.get("total").getAsInt());
        assertFalse(d.get("author").getAsBoolean());
        JsonObject c = d.getAsJsonArray("components").get(0).getAsJsonObject();
        assertEquals("acme/content/hero", c.get("name").getAsString());
        assertFalse(c.has("usages"));
        assertFalse(c.has("readmeText"));
    }

    @Test
    void theLibrarySittingInTheTemplateStructureStillReportsTheRequestedPage() {
        // on an instance the component is rendered from the template's structure, which is a page under /conf
        context.create().page("/conf/dept-addons/settings/wcm/templates/component-library/structure");
        context.currentResource(context.create().resource("/conf/dept-addons/settings/wcm/templates/component-library/structure/jcr:content/root/library"));
        com.day.cq.wcm.api.Page content = context.pageManager().getPage("/content/dept-addons/library");
        context.currentPage(content);
        assertEquals("/content/dept-addons/library", model().getPagePath(), "links must point at the library page, not at the template");
    }

    @Test
    void withoutACurrentPageBindingTheRequestsOwnResourceNamesThePage() {
        context.create().page("/conf/dept-addons/settings/wcm/templates/component-library/structure");
        context.currentResource(context.create().resource("/conf/dept-addons/settings/wcm/templates/component-library/structure/jcr:content/root/library"));
        context.requestPathInfo().setResourcePath("/content/dept-addons/library");
        assertEquals("/content/dept-addons/library", model().getPagePath());
    }

    @Test
    void theSuffixSelectsTheComponentWhoseDetailIsEmbedded() throws Exception {
        SnapshotStore.write(TestAem.resolverWithAssetWrites(context), SampleSnapshot.snapshot("Hero"), p -> { });
        context.runMode("author");
        context.requestPathInfo().setSuffix("/acme/content/hero");
        JsonObject d = data(model());
        assertTrue(d.get("author").getAsBoolean());
        JsonObject c = d.getAsJsonArray("components").get(0).getAsJsonObject();
        assertEquals(2, c.getAsJsonArray("usages").size());
        assertTrue(c.has("layouts"));
    }

    @Test
    void theEmbeddedJsonCannotEndItsScriptBlock() throws Exception {
        SnapshotStore.write(TestAem.resolverWithAssetWrites(context), SampleSnapshot.snapshot("</script><b>x</b>"), p -> { });
        String json = model().getDataJson();
        assertFalse(json.contains("</script>"));
        assertFalse(json.contains("<"));
    }
}
