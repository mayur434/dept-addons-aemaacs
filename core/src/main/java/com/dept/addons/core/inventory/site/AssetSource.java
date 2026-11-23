package com.dept.addons.core.inventory.site;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What the library pages read live from the DAM when they are rendered: a component's thumbnail and gallery images, and its
 * README. Each is found by path in {@code <assetRoot>/<component>/} and is simply absent when it is not there (on Publish: not
 * published), so its section is hidden.
 */
public interface AssetSource {

    /** One gallery image: the file name, its repository path and "desktop", "mobile" or null. */
    final class Layout {
        public final String name;
        public final String path;
        public final String type;
        public final boolean unpublished;

        public Layout(String name, String path, String type, boolean unpublished) {
            this.name = name;
            this.path = path;
            this.type = type;
            this.unpublished = unpublished;
        }
    }

    /** The images of a component's DAM folder. */
    final class Images {
        public static final Images NONE = new Images(null, Collections.<Layout>emptyList());

        public final String thumbnailPath;
        public final List<Layout> layouts;

        public Images(String thumbnailPath, List<Layout> layouts) {
            this.thumbnailPath = thumbnailPath;
            this.layouts = Collections.unmodifiableList(new ArrayList<Layout>(layouts));
        }
    }

    /** A README that is there, and whether it is on Author only. */
    final class Readme {
        public final String text;
        public final boolean unpublished;

        public Readme(String text, boolean unpublished) {
            this.text = text;
            this.unpublished = unpublished;
        }
    }

    Images images(SnapshotData.ProjectState project, String componentName);

    /** The README of the component, or null when there is none. */
    Readme readme(SnapshotData.ProjectState project, String componentName);
}
