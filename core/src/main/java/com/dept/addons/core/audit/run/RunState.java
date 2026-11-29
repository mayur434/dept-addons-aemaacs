package com.dept.addons.core.audit.run;

/** Where a run is. A finished state never changes. */
public enum RunState {

    QUEUED,
    RUNNING,
    SUCCEEDED,
    FAILED,
    STOPPED,
    /** Not started: another run was active, or the run limit was used up. */
    REJECTED;

    public boolean isFinished() {
        return this != QUEUED && this != RUNNING;
    }
}
