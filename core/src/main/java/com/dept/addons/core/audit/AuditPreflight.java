package com.dept.addons.core.audit;

import com.dept.addons.core.common.repository.ComponentFolder;
import com.dept.addons.core.common.repository.ProjectFolders;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.util.ArrayList;
import java.util.List;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * The checks of a request that need the repository: the projects and folders exist for the given resolver, and the selection
 * is not larger than one run may read. The start request checks with the caller's resolver, so it can tell nobody about
 * folders they cannot read; the prepare stage checks again with the service user.
 */
public final class AuditPreflight {

    private AuditPreflight() {
    }

    public static List<ValidationIssue> check(ResourceResolver resolver, AuditRequest request, AuditLimits limits) {
        List<ValidationIssue> issues = new ArrayList<ValidationIssue>();
        List<String> known = ProjectFolders.names(resolver);
        int components = 0;
        for (String project : request.getProjects()) {
            if (!known.contains(project)) {
                issues.add(new ValidationIssue("projects", "not-found",
                        "/apps/" + project + " has no components, does not exist, or you may not read it."));
            } else if (components <= limits.components) {
                components += ComponentFolder.count(resolver.getResource("/apps/" + project + "/components"), limits.components - components);
            }
        }
        if (components > limits.components) {
            issues.add(new ValidationIssue("projects", "too-many-components", "The selected projects hold more than " + limits.components
                    + " components, which is more than one run may read. Choose fewer projects."));
        }
        exist(resolver, issues, "contentRoots", request.getContentRoots());
        exist(resolver, issues, "experienceFragmentRoots", request.getExperienceFragmentRoots());
        exist(resolver, issues, "leaveOutFolders", request.getLeaveOutFolders());
        exist(resolver, issues, "sampleFolders", request.getSampleFolders());
        exist(resolver, issues, "templates", request.getTemplates());
        return issues;
    }

    private static void exist(ResourceResolver resolver, List<ValidationIssue> issues, String field, List<String> paths) {
        for (String path : paths) {
            if (resolver.getResource(path) == null) {
                issues.add(new ValidationIssue(field, "not-found", path + " does not exist, or you may not read it."));
            }
        }
    }
}
