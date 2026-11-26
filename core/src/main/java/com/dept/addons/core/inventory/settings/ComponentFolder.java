package com.dept.addons.core.inventory.settings;

import org.apache.sling.api.resource.Resource;

/** Asks whether a folder under {@code /apps} holds components, without loading the instance's component list. */
public final class ComponentFolder {

    private static final int MAX_DEPTH = 12;

    private ComponentFolder() {
    }

    /** True when the folder holds a {@code cq:Component} at any depth; the walk stops at the first one. */
    public static boolean holdsAComponent(Resource folder) {
        return holdsAComponent(folder, 0);
    }

    private static boolean holdsAComponent(Resource folder, int depth) {
        if (folder == null) {
            return false;
        }
        for (Resource child : folder.getChildren()) {
            if ("cq:Component".equals(child.getValueMap().get("jcr:primaryType", String.class))) {
                return true;
            }
            if (depth < MAX_DEPTH && holdsAComponent(child, depth + 1)) {
                return true;
            }
        }
        return false;
    }
}
