package com.dept.addons.core.inventory.snapshot;

/** Resource type spelling shared by the scan and the snapshot, so both always use the same key. */
public final class ResourceTypes {

    private ResourceTypes() {
    }

    /**
     * Drops a leading /apps/ or /libs/ so an overlay and its original collapse into one component, as the extension did
     * (context.md D1). A relative resource type is returned unchanged.
     */
    public static String normalise(String resourceType) {
        if (resourceType.startsWith("/apps/")) {
            return resourceType.substring("/apps/".length());
        }
        if (resourceType.startsWith("/libs/")) {
            return resourceType.substring("/libs/".length());
        }
        return resourceType;
    }
}
