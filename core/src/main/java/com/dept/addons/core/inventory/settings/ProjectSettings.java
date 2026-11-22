package com.dept.addons.core.inventory.settings;

import java.util.Collections;
import java.util.List;

/**
 * One project (an {@code /apps/<name>} folder) and the repository folders that belong to it. Components are read from
 * {@code /apps/<name>/components} (the extension's default {@code components.root}); the content, asset and configuration
 * roots default from the name and may be changed.
 */
public final class ProjectSettings {

    public final String name;
    public final List<String> contentRoots;
    public final List<String> damRoots;
    public final List<String> confRoots;

    public ProjectSettings(String name, List<String> contentRoots, List<String> damRoots, List<String> confRoots) {
        this.name = name;
        this.contentRoots = Collections.unmodifiableList(contentRoots);
        this.damRoots = Collections.unmodifiableList(damRoots);
        this.confRoots = Collections.unmodifiableList(confRoots);
    }

    /** The conventional layout: {@code /content/<app>}, {@code /content/dam/<app>} and {@code /conf/<app>}. */
    public static ProjectSettings defaultsFor(String app) {
        return new ProjectSettings(app, Collections.singletonList("/content/" + app),
                Collections.singletonList("/content/dam/" + app), Collections.singletonList("/conf/" + app));
    }

    /**
     * The same project with the conventional path wherever none was chosen. The console's path pickers may be left empty:
     * empty means {@code /content/<name>}, {@code /content/dam/<name>} and {@code /conf/<name>}.
     */
    public ProjectSettings withDefaults() {
        ProjectSettings d = defaultsFor(name);
        return new ProjectSettings(name, contentRoots.isEmpty() ? d.contentRoots : contentRoots,
                damRoots.isEmpty() ? d.damRoots : damRoots, confRoots.isEmpty() ? d.confRoots : confRoots);
    }

    public String componentRoot() {
        return "/apps/" + name + "/components";
    }

    /** Where this project's component images and READMEs live: {@code <first asset root>/catalog}, as in the extension. */
    public String assetRoot() {
        return damRoots.get(0) + "/catalog";
    }
}
