package com.dept.addons.core.inventory.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.day.cq.replication.ReplicationStatus;
import com.day.cq.replication.Replicator;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class RepositoryAssetsTest {

    private static final java.util.List<String> THUMBS = Arrays.asList("thumbnail.png", "thumbnail.svg", "thumbnail.jpg");
    private final AemContext context = new AemContext(ResourceResolverType.JCR_MOCK);
    private final SnapshotData.ProjectState project = new SnapshotData.ProjectState();
    private final Replicator replicator = mock(Replicator.class);

    @BeforeEach
    void setUp() {
        project.name = "acme";
        project.assetRoot = "/content/dam/acme/catalog";
    }

    private void asset(String file, String text) {
        context.create().asset("/content/dam/acme/catalog/content/hero/" + file, new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), "image/png");
    }

    private void activated(String file, boolean yes) {
        ReplicationStatus st = mock(ReplicationStatus.class);
        when(st.isActivated()).thenReturn(yes);
        when(replicator.getReplicationStatus(any(javax.jcr.Session.class), org.mockito.ArgumentMatchers.eq("/content/dam/acme/catalog/content/hero/" + file))).thenReturn(st);
    }

    private RepositoryAssets assets(boolean author) {
        return new RepositoryAssets(context.resourceResolver(), THUMBS, author, replicator);
    }

    @Test
    void theThumbnailAndTheGalleryComeFromTheFolderInTheExtensionsOrder() {
        asset("zeta.png", "x");
        asset("mobile.png", "x");
        asset("desktop.png", "x");
        asset("thumbnail.png", "x");
        context.create().asset("/content/dam/acme/catalog/content/hero/README.md", new ByteArrayInputStream("# Hi".getBytes(StandardCharsets.UTF_8)), "text/markdown");
        AssetSource.Images images = assets(false).images(project, "content/hero");
        assertEquals("/content/dam/acme/catalog/content/hero/thumbnail.png", images.thumbnailPath);
        assertEquals(Arrays.asList("desktop.png", "mobile.png", "zeta.png"), Arrays.asList(images.layouts.get(0).name, images.layouts.get(1).name, images.layouts.get(2).name));
        assertEquals("desktop", images.layouts.get(0).type);
        assertEquals("/content/dam/acme/catalog/content/hero/desktop.png", images.layouts.get(0).path);
    }

    @Test
    void noFolderMeansNoImages() {
        AssetSource.Images images = assets(false).images(project, "content/missing");
        assertNull(images.thumbnailPath);
        assertTrue(images.layouts.isEmpty());
        project.assetRoot = "";
        assertNull(assets(false).images(project, "content/hero").thumbnailPath);
        assertNull(assets(false).readme(null, "content/hero"));
    }

    @Test
    void theReadmeIsReadByPath() {
        context.create().asset("/content/dam/acme/catalog/content/hero/README.md", new ByteArrayInputStream("# Title\n\nText".getBytes(StandardCharsets.UTF_8)), "text/markdown");
        AssetSource.Readme readme = assets(false).readme(project, "content/hero");
        assertEquals("# Title\n\nText", readme.text);
        assertFalse(readme.unpublished);
    }

    @Test
    void noReadmeMeansNoSection() {
        asset("desktop.png", "x");
        assertNull(assets(false).readme(project, "content/hero"));
    }

    @Test
    void aHugeReadmeIsCutAtTheLimit() throws Exception {
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < RepositoryAssets.MAX_README_BYTES + 5000; i++) {
            big.append('a');
        }
        assertEquals(RepositoryAssets.MAX_README_BYTES, RepositoryAssets.readCapped(new ByteArrayInputStream(big.toString().getBytes(StandardCharsets.UTF_8))).length());
        assertEquals("short", RepositoryAssets.readCapped(new ByteArrayInputStream("short".getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void onAuthorUnpublishedFilesAreMarked() {
        asset("desktop.png", "x");
        asset("mobile.png", "x");
        context.create().asset("/content/dam/acme/catalog/content/hero/README.md", new ByteArrayInputStream("# Hi".getBytes(StandardCharsets.UTF_8)), "text/markdown");
        activated("desktop.png", true);
        activated("mobile.png", false);
        activated("README.md", false);
        AssetSource.Images images = assets(true).images(project, "content/hero");
        assertFalse(images.layouts.get(0).unpublished);
        assertTrue(images.layouts.get(1).unpublished);
        assertTrue(assets(true).readme(project, "content/hero").unpublished);
    }

    @Test
    void aFileWithoutAReplicationStatusCountsAsNotPublishedOnAuthor() {
        asset("desktop.png", "x");
        assertTrue(assets(true).images(project, "content/hero").layouts.get(0).unpublished);
    }

    @Test
    void onPublishNothingIsCheckedAndNothingIsMarked() {
        asset("desktop.png", "x");
        context.create().asset("/content/dam/acme/catalog/content/hero/README.md", new ByteArrayInputStream("# Hi".getBytes(StandardCharsets.UTF_8)), "text/markdown");
        assertFalse(assets(false).images(project, "content/hero").layouts.get(0).unpublished);
        assertFalse(assets(false).readme(project, "content/hero").unpublished);
        verifyNoInteractions(replicator);
    }

    @Test
    void withoutAReplicatorNothingIsMarkedEvenOnAuthor() {
        asset("desktop.png", "x");
        assertFalse(new RepositoryAssets(context.resourceResolver(), THUMBS, true, null).images(project, "content/hero").layouts.get(0).unpublished);
    }
}
