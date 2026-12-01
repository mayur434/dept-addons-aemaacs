package com.dept.addons.core.audit.run;

/** Where a run is. A finished state never changes. */
public enum RunState {

    /** Waiting for the time it was scheduled for. */
    SCHEDULED,
    QUEUED,
    RUNNING,
    SUCCEEDED,
    FAILED,
    STOPPED,
    /** Not started: the request could not run (selection, index, limit, pause, or another run active). */
    REJECTED;

    public boolean isFinished() {
        return this != SCHEDULED && this != QUEUED && this != RUNNING;
    }
}
