package com.dept.addons.core.inventory.refresh;

import com.dept.addons.core.inventory.snapshot.ProjectStatus;
import com.dept.addons.core.inventory.snapshot.SnapshotFiles;
import java.util.Collections;
import java.util.List;

/** What one refresh produced. {@code files} is null when the previous snapshot must be kept (a project failed). */
public final class RefreshResult {

    public final SnapshotFiles files;
    public final List<ProjectStatus> projects;
    public final List<String> warnings;
    public final int components;
    public final long pagesSeen;
    public final long pagesCounted;
    public final long nodesVisited;

    RefreshResult(SnapshotFiles files, List<ProjectStatus> projects, List<String> warnings, int components, long pagesSeen,
            long pagesCounted, long nodesVisited) {
        this.files = files;
        this.projects = Collections.unmodifiableList(projects);
        this.warnings = Collections.unmodifiableList(warnings);
        this.components = components;
        this.pagesSeen = pagesSeen;
        this.pagesCounted = pagesCounted;
        this.nodesVisited = nodesVisited;
    }

    public boolean anyFailed() {
        for (ProjectStatus p : projects) {
            if (p.state == ProjectStatus.State.FAILED) {
                return true;
            }
        }
        return false;
    }
}
