package com.dept.addons.core.inventory.console;

import com.dept.addons.core.inventory.settings.PlatformFolders;
import com.dept.addons.core.inventory.settings.ProjectSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * Finds the projects an administrator can choose: the custom apps of this instance, that is the folders
 * {@code /apps/<name>} that hold at least one component under {@code components}, minus the platform folders. Only the folders
 * of {@code /apps} are looked at, and for each only until its first component is found, so the component list of the whole
 * instance is never loaded. Run with the add-on's read-only service user.
 */
public final class ProjectDiscovery {

    private static final int MAX_DEPTH = 12;

    private ProjectDiscovery() {
    }

    /** The default settings of each candidate project, in name order. */
    public static List<ProjectSettings> candidates(ResourceResolver resolver) {
        List<ProjectSettings> out = new ArrayList<ProjectSettings>();
        Resource apps = resolver.getResource("/apps");
        if (apps == null) {
            return out;
        }
        Set<String> names = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (Resource app : apps.getChildren()) {
            if (!PlatformFolders.isPlatform(app.getName()) && holdsAComponent(app.getChild("components"), 0)) {
                names.add(app.getName());
            }
        }
        for (String n : names) {
            out.add(ProjectSettings.defaultsFor(n));
        }
        return out;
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
