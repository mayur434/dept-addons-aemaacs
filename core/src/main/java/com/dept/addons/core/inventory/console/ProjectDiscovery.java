package com.dept.addons.core.inventory.console;

import com.dept.addons.core.common.repository.ProjectFolders;
import com.dept.addons.core.inventory.settings.ProjectSettings;
import java.util.ArrayList;
import java.util.List;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * The projects the Setup console offers: every folder {@link ProjectFolders} finds, with the default settings of a new
 * project. Run with the add-on's read-only service user.
 */
public final class ProjectDiscovery {

    private ProjectDiscovery() {
    }

    /** The default settings of each candidate project, in name order. */
    public static List<ProjectSettings> candidates(ResourceResolver resolver) {
        List<ProjectSettings> out = new ArrayList<ProjectSettings>();
        for (String name : ProjectFolders.names(resolver)) {
            out.add(ProjectSettings.defaultsFor(name));
        }
        return out;
    }
}
