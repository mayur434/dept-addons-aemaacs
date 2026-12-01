package com.dept.addons.core.common.repository;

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

    /**
     * The number of components in the folder, counted only as far as needed to know whether there are more than {@code max}:
     * the result is never larger than {@code max + 1}.
     */
    public static int count(Resource folder, int max) {
        return count(folder, 0, max + 1);
    }

    private static int count(Resource folder, int depth, int stopAt) {
        if (folder == null) {
            return 0;
        }
        int found = 0;
        for (Resource child : folder.getChildren()) {
            if (found >= stopAt) {
                break;
            }
            if ("cq:Component".equals(child.getValueMap().get("jcr:primaryType", String.class))) {
                found++;
            }
            if (depth < MAX_DEPTH) {
                found += count(child, depth + 1, stopAt - found);
            }
        }
        return Math.min(found, stopAt);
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
