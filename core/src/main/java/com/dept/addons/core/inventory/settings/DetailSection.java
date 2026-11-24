package com.dept.addons.core.inventory.settings;

import java.util.Locale;

/**
 * The three audience sections of a component's detail page. The console chooses which of them the site carries at all; a
 * visitor may narrow the view further with the {@code sections} address parameter, for example {@code ?sections=business}.
 */
public enum DetailSection {
    /** What the component is and where it is live. */
    BUSINESS,
    /** The options an author sets in the dialog. */
    AUTHORS,
    /** Resource type, inheritance, relationships and code snippets. */
    TECH;

    /** The name used in the data block and in the address parameter. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The section called {@code text} (any case), or null. */
    public static DetailSection of(String text) {
        if (text == null) {
            return null;
        }
        for (DetailSection s : values()) {
            if (s.name().equalsIgnoreCase(text.trim())) {
                return s;
            }
        }
        return null;
    }
}
