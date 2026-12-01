package com.dept.addons.core.audit.summary;

import java.util.regex.Pattern;

/**
 * A name that may appear in the Business Summary. A title is whatever someone typed, so one that is a repository path or a
 * resource type is cut down to its last part: the summary holds neither.
 */
final class BusinessNames {

    private static final Pattern REPOSITORY = Pattern.compile(
            "(?i)(^|[\\s(\\[\"'=:,;])(/(apps|libs|content|conf|var|etc|home)/"
                    + "|(apps|libs|content|conf|core|wcm|foundation|cq|dam|granite|sling)/[^\\s]+/)");
    private static final Pattern TYPE = Pattern.compile("[^\\s/]+(/[^\\s/]+){2,}|/[^\\s]*|[^\\s]*/components/[^\\s]*");

    private BusinessNames() {
    }

    static String of(String name) {
        String text = name == null ? "" : name.trim();
        if (text.indexOf('/') < 0) {
            return text;
        }
        if (TYPE.matcher(text).matches()) {
            return lastPart(text);
        }
        if (REPOSITORY.matcher(text).find()) {
            StringBuilder out = new StringBuilder();
            for (String word : text.split("\\s+")) {
                out.append(out.length() == 0 ? "" : " ").append(word.indexOf('/') < 0 ? word : lastPart(word));
            }
            return out.toString();
        }
        return text;
    }

    private static String lastPart(String path) {
        String[] parts = path.split("/");
        for (int i = parts.length - 1; i >= 0; i--) {
            if (!parts[i].isEmpty()) {
                return parts[i];
            }
        }
        return "";
    }
}
