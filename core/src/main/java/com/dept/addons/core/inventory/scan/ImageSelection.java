package com.dept.addons.core.inventory.scan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Which of the files in a component's DAM folder are the card thumbnail and which make up the detail gallery. The rules
 * are the extension's: images are svg, png, jpg, jpeg and webp; the thumbnail is the first file named like a configured
 * thumbnail name, else the first image; the gallery is every image that is not named like a thumbnail, desktop first,
 * then mobile, then the rest by name. Used on Author when scoring and on Author and Publish when a page is rendered, so
 * both tiers choose identically.
 */
public final class ImageSelection {

    private static final Pattern IMAGE = Pattern.compile(".+\\.(svg|png|jpe?g|webp)$", Pattern.CASE_INSENSITIVE);

    /** One gallery image; {@code type} is "desktop", "mobile" or null. */
    public static final class Image {
        public final String name;
        public final String type;

        Image(String name, String type) {
            this.name = name;
            this.type = type;
        }
    }

    /** File name of the thumbnail, or null when the folder has no image. */
    public final String thumbnail;
    public final List<Image> gallery;

    private ImageSelection(String thumbnail, List<Image> gallery) {
        this.thumbnail = thumbnail;
        this.gallery = Collections.unmodifiableList(gallery);
    }

    public static boolean isImage(String fileName) {
        return IMAGE.matcher(fileName).matches();
    }

    public static ImageSelection of(List<String> fileNamesInOrder, List<String> thumbnailNames) {
        String thumbnail = null;
        String firstImage = null;
        List<Image> gallery = new ArrayList<Image>();
        for (String name : fileNamesInOrder) {
            if (!isImage(name)) {
                continue;
            }
            if (isThumbnailName(name, thumbnailNames)) {
                if (thumbnail == null) {
                    thumbnail = name;
                }
                continue;
            }
            if (firstImage == null) {
                firstImage = name;
            }
            gallery.add(new Image(name, typeOf(name)));
        }
        Collections.sort(gallery, new Comparator<Image>() {
            @Override
            public int compare(Image a, Image b) {
                int pa = priority(a.type);
                int pb = priority(b.type);
                return pa != pb ? Integer.compare(pa, pb) : a.name.compareToIgnoreCase(b.name);
            }
        });
        return new ImageSelection(thumbnail != null ? thumbnail : firstImage, gallery);
    }

    private static boolean isThumbnailName(String name, List<String> thumbnailNames) {
        for (String t : thumbnailNames) {
            if (t.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    private static String typeOf(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        String base = dot >= 0 ? lower.substring(0, dot) : lower;
        if (base.equals("desktop") || base.startsWith("desktop-") || base.startsWith("desktop_")) {
            return "desktop";
        }
        if (base.equals("mobile") || base.startsWith("mobile-") || base.startsWith("mobile_")) {
            return "mobile";
        }
        return null;
    }

    private static int priority(String type) {
        return "desktop".equals(type) ? 0 : "mobile".equals(type) ? 1 : 2;
    }
}
