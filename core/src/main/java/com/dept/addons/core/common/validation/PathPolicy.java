package com.dept.addons.core.common.validation;

/**
 * The only place that decides which repository paths an administrator may type into the Setup console. Settings are
 * repository content that a background job later reads with a service user, so every path is checked for shape (no
 * relative segments, no odd characters) and for where it lives. The add-on's own folders are never valid inputs: they
 * would make the library scan itself.
 */
public final class PathPolicy {

    public enum Kind {
        /** Pages that are scanned for "where used". */
        CONTENT("/content/", 2),
        /** Asset folders (component images, content fragments). */
        DAM("/content/dam/", 3),
        /** Configuration folders (templates, policies). */
        CONF("/conf/", 2),
        /** Parent of the library page. */
        PAGE_PARENT("/content/", 2);

        final String prefix;
        final int minDepth;

        Kind(String prefix, int minDepth) {
            this.prefix = prefix;
            this.minDepth = minDepth;
        }
    }

    /** Folders owned by the add-on; never a valid project root. */
    public static final String OWN_CONTENT = "/content/dept-addons";
    public static final String OWN_DAM = "/content/dam/dept-addons";
    public static final String OWN_CONF = "/conf/dept-addons";

    private static final int MAX_LENGTH = 512;

    private PathPolicy() {
    }

    /** Returns null when the path is acceptable for the kind, otherwise a message for the administrator. */
    public static String check(String path, Kind kind) {
        if (path == null || path.isEmpty()) {
            return "Choose a folder.";
        }
        if (path.length() > MAX_LENGTH) {
            return "The path is too long (more than " + MAX_LENGTH + " characters).";
        }
        if (path.charAt(0) != '/') {
            return "The path must start with /.";
        }
        if (path.endsWith("/")) {
            return "The path must not end with /.";
        }
        String[] segments = path.substring(1).split("/", -1);
        for (String s : segments) {
            if (s.isEmpty()) {
                return "The path has an empty part (//).";
            }
            if (s.equals(".") || s.equals("..")) {
                return "The path must not have . or .. parts.";
            }
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' || c == '_'
                        || c == '.';
                if (!ok) {
                    return "'" + s + "' has a character that is not allowed. Use letters, numbers and - _ . only.";
                }
            }
        }
        if (!(path + "/").startsWith(kind.prefix)) {
            return "The path must be inside " + kind.prefix.substring(0, kind.prefix.length() - 1) + ".";
        }
        if (kind != Kind.DAM && (kind == Kind.CONTENT || kind == Kind.PAGE_PARENT) && isUnder(path, "/content/dam")) {
            return "This is an assets folder. Choose it in the Assets field instead.";
        }
        if (segments.length < kind.minDepth) {
            return "The path is too wide. Choose a folder inside " + kind.prefix.substring(0, kind.prefix.length() - 1) + ".";
        }
        if (isUnder(path, OWN_CONTENT) || isUnder(path, OWN_DAM) || isUnder(path, OWN_CONF)) {
            if (kind != Kind.PAGE_PARENT || !isUnder(path, OWN_CONTENT)) {
                return "This folder belongs to DEPT Addons itself and cannot be used for a project.";
            }
        }
        return null;
    }

    /** True when the path is the root itself or lies below it. */
    public static boolean isUnder(String path, String root) {
        return path.equals(root) || path.startsWith(root + "/");
    }
}
