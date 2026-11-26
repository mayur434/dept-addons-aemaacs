package com.dept.addons.core.inventory.refresh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.Resource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class LibraryPageTest {

    private final AemContext context = new AemContext();
    private Resource content;

    @BeforeEach
    void page() {
        content = context.create().resource("/content/dept-addons/component-library/jcr:content");
        context.create().resource("/content/dept-addons/component-library/jcr:content/root", "sling:resourceType", "dept-addons/components/container");
        content = context.resourceResolver().getResource("/content/dept-addons/component-library/jcr:content");
    }

    private Resource at(String path) {
        return context.resourceResolver().getResource("/content/dept-addons/component-library/jcr:content/root/" + path);
    }

    @Test
    void theTopAndTheFooterAreWrittenWhenTheyAreMissing() throws Exception {
        assertTrue(LibraryPage.seed(context.resourceResolver(), content, "What we build with."));
        assertEquals("dept-addons/components/title", at("hero/title").getValueMap().get("sling:resourceType", String.class));
        assertNull(at("hero/title").getValueMap().get("jcr:title", String.class), "the title follows the page title until an author types one");
        assertEquals("h6", at("hero/badge").getValueMap().get("type", String.class));
        assertEquals("Component Library", at("hero/badge").getValueMap().get("jcr:title", String.class));
        assertEquals("<p>What we build with.</p>", at("hero/text").getValueMap().get("text", String.class));
        assertEquals("<p>" + LibraryPage.DEFAULT_FOOTER + "</p>", at("footer/text").getValueMap().get("text", String.class));
    }

    @Test
    void whatAnAuthorChangedIsNeverWrittenAgain() throws Exception {
        LibraryPage.seed(context.resourceResolver(), content, "First");
        ModifiableValueMap title = at("hero/title").adaptTo(ModifiableValueMap.class);
        title.put("jcr:title", "Our components");
        ModifiableValueMap footer = at("footer/text").adaptTo(ModifiableValueMap.class);
        footer.put("text", "<p>Made by us</p>");
        context.resourceResolver().delete(at("hero/text"));
        context.resourceResolver().commit();

        assertFalse(LibraryPage.seed(context.resourceResolver(), content, "Second"));
        assertEquals("Our components", at("hero/title").getValueMap().get("jcr:title", String.class));
        assertEquals("<p>Made by us</p>", at("footer/text").getValueMap().get("text", String.class));
        assertNull(at("hero/text"), "a text an author removed does not come back");
    }

    @Test
    void anEmptyDescriptionWritesNoText() throws Exception {
        LibraryPage.seed(context.resourceResolver(), content, "   ");
        assertNull(at("hero/text"));
        assertTrue(at("hero/title") != null);
    }

    @Test
    void theDescriptionIsEscapedBecauseTheTextIsRich() throws Exception {
        LibraryPage.seed(context.resourceResolver(), content, "A <b>bold</b> & \"quoted\" claim");
        assertEquals("<p>A &lt;b&gt;bold&lt;/b&gt; &amp; &quot;quoted&quot; claim</p>", at("hero/text").getValueMap().get("text", String.class));
    }

    @Test
    void aPageWithoutARootIsLeftAlone() throws Exception {
        context.create().resource("/content/dept-addons/other/jcr:content");
        assertFalse(LibraryPage.seed(context.resourceResolver(), context.resourceResolver().getResource("/content/dept-addons/other/jcr:content"), "x"));
    }

    @Test
    void aTopAreaFromBeforeTheTagExistedGetsTheTagOnce() throws Exception {
        context.create().resource("/content/dept-addons/component-library/jcr:content/root/hero", "sling:resourceType", "dept-addons/components/container");
        context.create().resource("/content/dept-addons/component-library/jcr:content/root/hero/title", "jcr:title", "Mine");
        assertTrue(LibraryPage.seed(context.resourceResolver(), content, ""));
        assertEquals("Component Library", at("hero/badge").getValueMap().get("jcr:title", String.class));
        assertEquals("Mine", at("hero/title").getValueMap().get("jcr:title", String.class), "the author's title is untouched");
        assertEquals(Integer.valueOf(LibraryPage.SEED_VERSION), at("hero").getValueMap().get("seedVersion", Integer.class));

        context.resourceResolver().delete(at("hero/badge"));
        context.resourceResolver().commit();
        assertFalse(LibraryPage.seed(context.resourceResolver(), content, ""));
        assertNull(at("hero/badge"), "a tag an author removed does not come back");
    }
}
