package com.dept.addons.core.common.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * Finds the projects an administrator can choose: the folders {@code /apps/<name>} that hold at least one component under
 * {@code components}, minus the platform folders. Only the folders of {@code /apps} are looked at, and for each only until
 * its first component is found, so the component list of the whole instance is never loaded.
 */
public final class ProjectFolders {

    private ProjectFolders() {
    }

    /** The names of the projects the resolver can read, in name order. */
    public static List<String> names(ResourceResolver resolver) {
        Resource apps = resolver.getResource("/apps");
        Set<String> names = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        if (apps != null) {
            for (Resource app : apps.getChildren()) {
                if (!PlatformFolders.isPlatform(app.getName()) && ComponentFolder.holdsAComponent(app.getChild("components"))) {
                    names.add(app.getName());
                }
            }
        }
        return new ArrayList<String>(names);
    }
}
