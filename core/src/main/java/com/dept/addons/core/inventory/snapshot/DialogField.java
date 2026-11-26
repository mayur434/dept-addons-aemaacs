package com.dept.addons.core.inventory.snapshot;

/**
 * One author-facing dialog field. Default values are deliberately not carried: they can hold secrets or personal data.
 * {@code tab} is the title of the dialog tab the field sits on, {@code description} its help text, and {@code detail} a short
 * summary of its choices or limits (the options of a select, a maximum, the folder a path picker starts in); all may be empty.
 */
public final class DialogField {

    public final String name;
    public final String label;
    public final String type;
    public final boolean required;
    public final String tab;
    public final String description;
    public final String detail;

    public DialogField(String name, String label, String type, boolean required) {
        this(name, label, type, required, "", "", "");
    }

    public DialogField(String name, String label, String type, boolean required, String tab, String description, String detail) {
        this.name = name;
        this.label = label;
        this.type = type;
        this.required = required;
        this.tab = tab;
        this.description = description;
        this.detail = detail;
    }
}
