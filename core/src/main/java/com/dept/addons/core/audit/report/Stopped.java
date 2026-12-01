package com.dept.addons.core.audit.report;

/** The run was asked to stop while a report was being written. */
final class Stopped extends RuntimeException {

    private static final long serialVersionUID = 1L;

    Stopped() {
        super("The run was stopped", null, false, false);
    }
}
