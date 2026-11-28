package com.dept.addons.core.inventory.console;

import com.dept.addons.core.inventory.settings.ComponentFolder;
import com.dept.addons.core.inventory.settings.PlatformFolders;
import com.dept.addons.core.inventory.settings.PathPolicy;
import com.dept.addons.core.inventory.settings.ProjectSettings;
import com.dept.addons.core.inventory.settings.SettingsValidator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * What the console learns when an administrator picks a project (an {@code /apps/<name>} folder): the folders that belong to it by
 * the naming convention, whether each exists, and, where the conventional folder is missing, existing folders whose name looks
 * like the project's. The console fills its pickers from this, so choosing the project is enough in the usual case.
 */
public final class ProjectResolution {

    /** One kind of folder (pages, assets or configuration). */
    public static final class Folder {
        public final String path;
        public final boolean exists;
        public final List<String> candidates;

        Folder(String path, boolean exists, List<String> candidates) {
            this.path = path;
            this.exists = exists;
            this.candidates = Collections.unmodifiableList(candidates);
        }
    }

    static final int MAX_CANDIDATES = 5;
    static final int MIN_MATCH_LENGTH = 3;

    public final String project;
    /** False when the name is not a valid project name or is a platform folder; the other fields are then empty. */
    public final boolean valid;
    public final String message;
    public final String componentRoot;
    public final boolean componentRootExists;
    public final boolean hasComponents;
    public final Folder content;
    public final Folder dam;
    public final Folder conf;

    private ProjectResolution(String project, boolean valid, String message, String componentRoot, boolean componentRootExists,
            boolean hasComponents, Folder content, Folder dam, Folder conf) {
        this.project = project;
        this.valid = valid;
        this.message = message;
        this.componentRoot = componentRoot;
        this.componentRootExists = componentRootExists;
        this.hasComponents = hasComponents;
        this.content = content;
        this.dam = dam;
        this.conf = conf;
    }

    public static ProjectResolution of(ResourceResolver resolver, String project) {
        if (!SettingsValidator.isProjectName(project) || PlatformFolders.isPlatform(project)) {
            String why = PlatformFolders.isPlatform(project) ? "'" + project + "' is a system folder, not a project."
                    : "A project name can only have letters, numbers and - _ .";
            return new ProjectResolution(String.valueOf(project), false, why, "", false, false, null, null, null);
        }
        ProjectSettings d = ProjectSettings.defaultsFor(project);
        String componentRoot = d.componentRoot();
        Resource components = resolver.getResource(componentRoot);
        boolean has = ComponentFolder.holdsAComponent(components);
        String message = components == null ? componentRoot + " does not exist, or you may not read it"
                : has ? "" : componentRoot + " has no components yet.";
        return new ProjectResolution(project, true, message, componentRoot, components != null, has,
                folder(resolver, d.contentRoots.get(0), "/content", project), folder(resolver, d.damRoots.get(0), "/content/dam", project),
                folder(resolver, d.confRoots.get(0), "/conf", project));
    }

    private static Folder folder(ResourceResolver resolver, String conventional, String parent, String project) {
        boolean exists = resolver.getResource(conventional) != null;
        List<String> candidates = new ArrayList<String>();
        if (!exists) {
            Resource p = resolver.getResource(parent);
            String needle = project.toLowerCase(Locale.ROOT);
            if (p != null) {
                for (Resource child : p.getChildren()) {
                    String name = child.getName().toLowerCase(Locale.ROOT);
                    if (candidates.size() < MAX_CANDIDATES && name.length() >= MIN_MATCH_LENGTH && !name.equals("dam")
                            && (name.contains(needle) || needle.contains(name)) && PathPolicy.check(child.getPath(), kindOf(parent)) == null) {
                        candidates.add(child.getPath());
                    }
                }
            }
        }
        return new Folder(conventional, exists, candidates);
    }

    private static PathPolicy.Kind kindOf(String parent) {
        return "/content/dam".equals(parent) ? PathPolicy.Kind.DAM : "/conf".equals(parent) ? PathPolicy.Kind.CONF : PathPolicy.Kind.CONTENT;
    }
}
