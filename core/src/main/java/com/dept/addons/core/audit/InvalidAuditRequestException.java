package com.dept.addons.core.audit;

import com.dept.addons.core.inventory.settings.ValidationIssue;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A request that must not run. It carries every problem, each with the field it belongs to, for the console. */
public final class InvalidAuditRequestException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    private final transient List<ValidationIssue> issues;

    InvalidAuditRequestException(List<ValidationIssue> issues) {
        super(describe(issues));
        this.issues = Collections.unmodifiableList(new ArrayList<ValidationIssue>(issues));
    }

    public List<ValidationIssue> getIssues() {
        return issues;
    }

    private static String describe(List<ValidationIssue> issues) {
        StringBuilder text = new StringBuilder();
        for (ValidationIssue issue : issues) {
            if (text.length() > 0) {
                text.append("; ");
            }
            text.append(issue);
        }
        return text.toString();
    }
}
