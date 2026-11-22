package com.dept.addons.core.inventory.console;

import com.dept.addons.core.inventory.settings.PlatformFolders;
import com.dept.addons.core.inventory.settings.ProjectSettings;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * Finds the projects an administrator can choose: the folders under {@code /apps} that contain components under
 * {@code components} and are not platform folders. Read only, run with the add-on's service user. The check for "has a
 * component" stops at the first one found and never reads more than {@link #PROBE_LIMIT} nodes of a folder, so listing
 * 100 projects stays cheap.
 */
public final class ProjectDiscovery {

    static final int PROBE_LIMIT = 2000;
    static final String COMPONENT = "cq:Component";

    private ProjectDiscovery() {
    }

    /** The default settings of each candidate project, in name order. */
    public static List<ProjectSettings> candidates(ResourceResolver resolver) {
        List<ProjectSettings> out = new ArrayList<ProjectSettings>();
        Resource apps = resolver.getResource("/apps");
        if (apps == null) {
            return out;
        }
        List<String> names = new ArrayList<String>();
        for (Resource child : apps.getChildren()) {
            String name = child.getName();
            if (!PlatformFolders.isPlatform(name) && hasComponents(child.getChild("components"))) {
                names.add(name);
            }
        }
        java.util.Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        for (String n : names) {
            out.add(ProjectSettings.defaultsFor(n));
        }
        return out;
    }

    static boolean hasComponents(Resource componentsFolder) {
        if (componentsFolder == null) {
            return false;
        }
        Deque<Resource> stack = new ArrayDeque<Resource>();
        stack.push(componentsFolder);
        int visited = 0;
        while (!stack.isEmpty() && visited < PROBE_LIMIT) {
            Resource r = stack.pop();
            visited++;
            if (COMPONENT.equals(r.getValueMap().get("jcr:primaryType", String.class))) {
                return true;
            }
            for (Resource c : r.getChildren()) {
                String t = c.getValueMap().get("jcr:primaryType", String.class);
                if (COMPONENT.equals(t) || "nt:folder".equals(t) || "sling:Folder".equals(t) || "sling:OrderedFolder".equals(t)) {
                    stack.push(c);
                }
            }
        }
        return false;
    }
}
