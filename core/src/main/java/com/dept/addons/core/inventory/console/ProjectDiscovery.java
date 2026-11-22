package com.dept.addons.core.inventory.console;

import com.day.cq.wcm.api.components.Component;
import com.day.cq.wcm.api.components.ComponentManager;
import com.dept.addons.core.inventory.settings.PlatformFolders;
import com.dept.addons.core.inventory.settings.ProjectSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * Finds the projects an administrator can choose: the custom apps of this instance, that is the folders
 * {@code /apps/<name>} that hold components under {@code components}, minus the platform folders. The components come from
 * the AEM component API ({@code ComponentManager#getComponents()}), so nothing walks the repository here. Run with the
 * add-on's read-only service user.
 */
public final class ProjectDiscovery {

    private static final Pattern APP_COMPONENT = Pattern.compile("^/apps/([^/]+)/components/.+");

    private ProjectDiscovery() {
    }

    /** The default settings of each candidate project, in name order. */
    public static List<ProjectSettings> candidates(ResourceResolver resolver) {
        List<ProjectSettings> out = new ArrayList<ProjectSettings>();
        ComponentManager components = resolver.adaptTo(ComponentManager.class);
        if (components == null) {
            return out;
        }
        Set<String> names = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (Component c : components.getComponents()) {
            Matcher m = APP_COMPONENT.matcher(c.getPath());
            if (m.matches() && !PlatformFolders.isPlatform(m.group(1))) {
                names.add(m.group(1));
            }
        }
        for (String n : names) {
            out.add(ProjectSettings.defaultsFor(n));
        }
        return out;
    }
}
