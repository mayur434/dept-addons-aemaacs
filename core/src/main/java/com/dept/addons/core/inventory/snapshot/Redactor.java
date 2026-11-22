package com.dept.addons.core.inventory.snapshot;

import java.util.regex.Pattern;

/**
 * Removes internal repository locations from free text before it goes into a snapshot that Publish serves to anonymous
 * visitors. Error messages and descriptions can quote paths ({@code /apps/...}, {@code /home/users/...}); those reveal the
 * code layout and user ids, so they are replaced by a marker.
 */
public final class Redactor {

    private static final Pattern INTERNAL = Pattern.compile("/(apps|libs|home|var|etc|oak:index|system|conf)(?![A-Za-z0-9_.-])(/[^\\s\"'<>)\\]]*[^\\s\"'<>)\\].,;:!?])?");

    private Redactor() {
    }

    public static String clean(String text) {
        if (text == null) {
            return null;
        }
        return INTERNAL.matcher(text).replaceAll("[path]");
    }
}
