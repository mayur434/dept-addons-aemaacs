package com.dept.addons.core.inventory.snapshot;

/** One author-facing dialog field. Default values are deliberately not carried: they can hold secrets or personal data. */
public final class DialogField {

    public final String name;
    public final String label;
    public final String type;
    public final boolean required;

    public DialogField(String name, String label, String type, boolean required) {
        this.name = name;
        this.label = label;
        this.type = type;
        this.required = required;
    }
}
