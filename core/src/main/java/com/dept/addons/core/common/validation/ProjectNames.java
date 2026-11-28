package com.dept.addons.core.common.validation;

import java.util.regex.Pattern;

/** What a project name may look like. A project is a folder under {@code /apps}, and its name builds repository paths. */
public final class ProjectNames {

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}");

    private ProjectNames() {
    }

    /** True when the text is acceptable as a project name. */
    public static boolean isValid(String name) {
        return name != null && NAME.matcher(name).matches() && !name.contains("..");
    }
}
