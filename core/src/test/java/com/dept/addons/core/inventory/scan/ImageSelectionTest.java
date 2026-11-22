package com.dept.addons.core.inventory.scan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ImageSelectionTest {

    private static final List<String> THUMBS = Arrays.asList("thumbnail.png", "thumbnail.svg", "thumbnail.jpg");

    private static List<String> names(ImageSelection s) {
        List<String> out = new ArrayList<String>();
        for (ImageSelection.Image i : s.gallery) {
            out.add(i.name);
        }
        return out;
    }

    @Test
    void imagesAreSvgPngJpgJpegAndWebpInAnyCase() {
        for (String n : new String[] {"a.svg", "a.PNG", "a.jpg", "a.JPEG", "a.webp"}) {
            assertTrue(ImageSelection.isImage(n), n);
        }
        for (String n : new String[] {"README.md", "a.gif", "a.pdf", "png", ".png"}) {
            assertFalse(ImageSelection.isImage(n), n);
        }
    }

    @Test
    void theThumbnailIsTheNamedFileEvenWhenItComesLate() {
        ImageSelection s = ImageSelection.of(Arrays.asList("hero.png", "README.md", "Thumbnail.PNG"), THUMBS);
        assertEquals("Thumbnail.PNG", s.thumbnail);
        assertEquals(Arrays.asList("hero.png"), names(s));
    }

    @Test
    void withoutANamedThumbnailTheFirstImageIsUsedAndStaysInTheGallery() {
        ImageSelection s = ImageSelection.of(Arrays.asList("README.md", "b.png", "a.png"), THUMBS);
        assertEquals("b.png", s.thumbnail);
        assertEquals(Arrays.asList("a.png", "b.png"), names(s));
    }

    @Test
    void theGalleryShowsDesktopThenMobileThenTheRestByName() {
        ImageSelection s = ImageSelection.of(Arrays.asList("zeta.png", "mobile.png", "alpha.png", "desktop-wide.png", "Mobile_small.png"), THUMBS);
        assertEquals(Arrays.asList("desktop-wide.png", "mobile.png", "Mobile_small.png", "alpha.png", "zeta.png"), names(s));
        assertEquals("desktop", s.gallery.get(0).type);
        assertEquals("mobile", s.gallery.get(1).type);
        assertNull(s.gallery.get(3).type);
    }

    @Test
    void aFolderWithoutImagesHasNone() {
        ImageSelection s = ImageSelection.of(Arrays.asList("README.md", "notes.txt"), THUMBS);
        assertNull(s.thumbnail);
        assertTrue(s.gallery.isEmpty());
    }
}
