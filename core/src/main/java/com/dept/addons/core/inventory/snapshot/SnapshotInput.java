package com.dept.addons.core.inventory.snapshot;

import com.dept.addons.core.inventory.settings.DetailSection;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Everything one run produced, handed to {@link SnapshotBuilder}. */
public final class SnapshotInput {

    public final Instant generatedAt;
    public final String generatorVersion;
    public final String libraryTitle;
    public final String libraryDescription;
    public final String whereUsed;
    public final String settingsHash;
    public final List<ProjectStatus> projects;
    public final List<ComponentEntry> components;
    /** The sections the component detail page carries; the page reads this from the data. */
    public final Set<DetailSection> detailSections;

    public SnapshotInput(Instant generatedAt, String generatorVersion, String libraryTitle,
            String libraryDescription, String whereUsed, String settingsHash, List<ProjectStatus> projects,
            List<ComponentEntry> components) {
        this(generatedAt, generatorVersion, libraryTitle, libraryDescription, whereUsed, settingsHash, projects, components,
                EnumSet.allOf(DetailSection.class));
    }

    public SnapshotInput(Instant generatedAt, String generatorVersion, String libraryTitle,
            String libraryDescription, String whereUsed, String settingsHash, List<ProjectStatus> projects,
            List<ComponentEntry> components, Set<DetailSection> detailSections) {
        this.detailSections = Collections.unmodifiableSet(detailSections.isEmpty() ? EnumSet.noneOf(DetailSection.class) : EnumSet.copyOf(detailSections));
        this.generatedAt = generatedAt;
        this.generatorVersion = generatorVersion;
        this.libraryTitle = libraryTitle;
        this.libraryDescription = libraryDescription;
        this.whereUsed = whereUsed;
        this.settingsHash = settingsHash;
        this.projects = Collections.unmodifiableList(projects);
        this.components = Collections.unmodifiableList(components);
    }
}
