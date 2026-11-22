package com.dept.addons.core.inventory.settings;

/** One problem found in the settings: which field, a stable code for tests and the UI, and a message for the person. */
public final class ValidationIssue {

    public final String field;
    public final String code;
    public final String message;

    public ValidationIssue(String field, String code, String message) {
        this.field = field;
        this.code = code;
        this.message = message;
    }

    @Override
    public String toString() {
        return field + " [" + code + "]: " + message;
    }
}
