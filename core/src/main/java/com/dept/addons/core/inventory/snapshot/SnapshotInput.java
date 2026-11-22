package com.dept.addons.core.inventory.snapshot;

import java.time.Instant;
import java.util.Collections;
import java.util.List;

/** Everything one run produced, handed to {@link SnapshotBuilder}. */
public final class SnapshotInput {

    public final Instant generatedAt;
    public final String generatorVersion;
    public final String flavour;
    public final String libraryTitle;
    public final String libraryDescription;
    public final String whereUsed;
    public final String settingsHash;
    public final List<ProjectStatus> projects;
    public final List<ComponentEntry> components;

    public SnapshotInput(Instant generatedAt, String generatorVersion, String flavour, String libraryTitle,
            String libraryDescription, String whereUsed, String settingsHash, List<ProjectStatus> projects,
            List<ComponentEntry> components) {
        this.generatedAt = generatedAt;
        this.generatorVersion = generatorVersion;
        this.flavour = flavour;
        this.libraryTitle = libraryTitle;
        this.libraryDescription = libraryDescription;
        this.whereUsed = whereUsed;
        this.settingsHash = settingsHash;
        this.projects = Collections.unmodifiableList(projects);
        this.components = Collections.unmodifiableList(components);
    }
}
