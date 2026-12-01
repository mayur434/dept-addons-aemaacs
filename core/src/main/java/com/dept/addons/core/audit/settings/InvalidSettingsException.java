package com.dept.addons.core.audit.settings;

import com.dept.addons.core.common.validation.ValidationIssue;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The settings were not saved because something in them is wrong. */
public final class InvalidSettingsException extends Exception {

    private static final long serialVersionUID = 1L;

    private final transient List<ValidationIssue> issues;

    InvalidSettingsException(List<ValidationIssue> issues) {
        // the message names no value: an exception may be logged, and a value may be an email address
        super("The settings are not valid (" + issues.size() + " problem(s))");
        this.issues = Collections.unmodifiableList(new ArrayList<ValidationIssue>(issues));
    }

    public List<ValidationIssue> getIssues() {
        return issues;
    }
}
