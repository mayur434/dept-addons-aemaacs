package com.dept.addons.core.inventory.settings;

import com.dept.addons.core.common.repository.ComponentFolder;
import com.dept.addons.core.common.repository.PlatformFolders;
import com.dept.addons.core.common.validation.PathPolicy;
import com.dept.addons.core.common.validation.ProjectNames;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.util.ArrayList;
import java.util.List;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * The checks that need the repository: every folder the settings name must exist and each project must hold components. They run
 * when the console validates and before it saves, so settings that point nowhere are never stored. {@link SettingsValidator}
 * covers shape; this covers existence. Only what the caller can read counts as existing.
 */
public final class RepositoryCheck {

    private RepositoryCheck() {
    }

    public static List<ValidationIssue> check(ResourceResolver resolver, InventorySettings s) {
        List<ValidationIssue> out = new ArrayList<ValidationIssue>();
        if (PathPolicy.check(s.pageParentPath, PathPolicy.Kind.PAGE_PARENT) == null && resolver.getResource(s.pageParentPath) == null) {
            out.add(new ValidationIssue("pageParentPath", "not-found", s.pageParentPath + " does not exist, or you may not read it. Choose a folder that exists."));
        }
        for (int i = 0; i < s.projects.size(); i++) {
            ProjectSettings p = s.projects.get(i);
            if (!ProjectNames.isValid(p.name) || PlatformFolders.isPlatform(p.name)) {
                continue; // the shape check already reports it
            }
            String field = "projects[" + i + "]";
            Resource components = resolver.getResource(p.componentRoot());
            if (components == null) {
                out.add(new ValidationIssue(field + ".name", "apps-missing", p.componentRoot() + " does not exist, or you may not read it. Pick a project that has components."));
            } else if (!ComponentFolder.holdsAComponent(components)) {
                out.add(new ValidationIssue(field + ".name", "no-components", p.componentRoot() + " has no components yet."));
            }
            missing(out, resolver, field + ".contentRoots", p.contentRoots);
            missing(out, resolver, field + ".damRoots", p.damRoots);
            missing(out, resolver, field + ".confRoots", p.confRoots);
        }
        return out;
    }

    private static void missing(List<ValidationIssue> out, ResourceResolver resolver, String field, List<String> roots) {
        for (String r : roots) {
            if (resolver.getResource(r) == null) {
                out.add(new ValidationIssue(field, "not-found", r + " does not exist, or you may not read it. Choose a folder that exists."));
            }
        }
    }
}
