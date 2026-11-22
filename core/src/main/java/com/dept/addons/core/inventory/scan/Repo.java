package com.dept.addons.core.inventory.scan;

/** Looks nodes up by absolute path. On AEM: {@code resolver.getResource(path)}. */
public interface Repo {

    /** The node at the path, or null when it does not exist or the reader may not see it. */
    RepoNode get(String absolutePath);
}
