package com.dept.addons.core.inventory.snapshot;

/** The outcome of scanning one project, so an empty or failed project is stated, never silent. */
public final class ProjectStatus {

    public enum State {
        OK, EMPTY, FAILED
    }

    public final String project;
    public final State state;
    public final int components;
    /** Free text for the administrator; internal paths are redacted before it is written. */
    public final String message;
    /** The DAM folder holding this project's component images and READMEs (a /content/dam path), used when pages render. */
    public final String assetRoot;

    public ProjectStatus(String project, State state, int components, String message, String assetRoot) {
        this.assetRoot = assetRoot;
        this.project = project;
        this.state = state;
        this.components = components;
        this.message = message;
    }
}
