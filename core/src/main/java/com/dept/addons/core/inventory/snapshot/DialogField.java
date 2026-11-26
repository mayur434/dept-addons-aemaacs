package com.dept.addons.core.inventory.snapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One author-facing dialog field, as the dialog defines it: where it is stored, what it stores, its help text, its default,
 * its validation and its choices. Everything comes from the dialog definition (code), never from content an author entered, so a
 * default value here is the one the dialog ships with. {@code dataType} is what the dialog declares with a {@code ./name@TypeHint}
 * field, or what the kind of field normally stores ({@code dataTypeDeclared} tells which).
 */
public final class DialogField {

    /** One choice of a dropdown, radio group or checkbox group. */
    public static final class Option {
        public final String text;
        public final String value;
        public final boolean selected;

        public Option(String text, String value, boolean selected) {
            this.text = text;
            this.value = value;
            this.selected = selected;
        }
    }

    public final String name;
    public final String label;
    public final String type;
    public final boolean required;
    public final String tab;
    /** The help text the dialog shows as the field's tooltip. */
    public final String description;
    public final String dataType;
    public final boolean dataTypeDeclared;
    public final String defaultValue;
    /** Validators and patterns the dialog sets, as text; empty when there are none. */
    public final String validation;
    public final String placeholder;
    /** Minimum, maximum, length and starting folder, as text; empty when there are none. */
    public final String limits;
    public final boolean multiple;
    public final List<Option> options;

    public DialogField(String name, String label, String type, boolean required) {
        this(name, label, type, required, "", "", "", false, "", "", "", "", false, new ArrayList<Option>());
    }

    public DialogField(String name, String label, String type, boolean required, String tab, String description, String dataType,
            boolean dataTypeDeclared, String defaultValue, String validation, String placeholder, String limits, boolean multiple,
            List<Option> options) {
        this.name = name;
        this.label = label;
        this.type = type;
        this.required = required;
        this.tab = tab;
        this.description = description;
        this.dataType = dataType;
        this.dataTypeDeclared = dataTypeDeclared;
        this.defaultValue = defaultValue;
        this.validation = validation;
        this.placeholder = placeholder;
        this.limits = limits;
        this.multiple = multiple;
        this.options = Collections.unmodifiableList(new ArrayList<Option>(options));
    }
}
