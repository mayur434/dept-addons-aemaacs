package com.dept.addons.core.audit.content;

/**
 * A content stage cannot go on, and repeating it would not help: the selection is larger than one run may read, or the server
 * stayed short of memory. The run is closed as failed with the message, which is written for the person who started it.
 */
public final class EndRun extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EndRun(String message) {
        super(message, null, false, false);
    }
}
