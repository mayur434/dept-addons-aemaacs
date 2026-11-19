package com.dept.addons.core.contentanalysis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * An immutable, validated request to run an audit. It travels as Sling job properties, so it can be turned into a
 * map of simple values ({@link #toJobProperties()}) and back ({@link #fromJobProperties(Map)}).
 *
 * <p>Scope: {@code appRoots} (where components live, e.g. {@code /apps/mysite}), {@code contentRoots} (pages,
 * e.g. {@code /content/mysite}) and {@code confRoots} (templates and policies, e.g. {@code /conf/mysite}).
 * {@code components} and {@code templates} narrow the report to individual items.
 */
public final class AuditRequest {

    public static final int DEFAULT_DUPLICATE_THRESHOLD = 50;
    static final int MAX_ENTRIES = 50;
    static final int MAX_LENGTH = 2048;

    static final String KEY_TYPE = "contentanalysis.type";
    static final String KEY_APP_ROOTS = "contentanalysis.appRoots";
    static final String KEY_CONTENT_ROOTS = "contentanalysis.contentRoots";
    static final String KEY_CONF_ROOTS = "contentanalysis.confRoots";
    static final String KEY_COMPONENTS = "contentanalysis.components";
    static final String KEY_TEMPLATES = "contentanalysis.templates";
    static final String KEY_FRAGMENTS = "contentanalysis.includeFragments";
    static final String KEY_THRESHOLD = "contentanalysis.duplicateThreshold";
    static final String KEY_REQUESTED_BY = "contentanalysis.requestedBy";

    private final AnalysisType type;
    private final String requestedBy;
    private final List<String> appRoots;
    private final List<String> contentRoots;
    private final List<String> confRoots;
    private final List<String> components;
    private final List<String> templates;
    private final boolean includeFragments;
    private final int duplicateThreshold;

    private AuditRequest(Builder b) {
        this.type = b.type;
        this.requestedBy = b.requestedBy;
        this.appRoots = Collections.unmodifiableList(new ArrayList<String>(b.appRoots));
        this.contentRoots = Collections.unmodifiableList(new ArrayList<String>(b.contentRoots));
        this.confRoots = Collections.unmodifiableList(new ArrayList<String>(b.confRoots));
        this.components = Collections.unmodifiableList(new ArrayList<String>(b.components));
        this.templates = Collections.unmodifiableList(new ArrayList<String>(b.templates));
        this.includeFragments = b.includeFragments;
        this.duplicateThreshold = b.duplicateThreshold;
    }

    public static Builder builder(AnalysisType type, String requestedBy) {
        return new Builder(type, requestedBy);
    }

    public AnalysisType getType() {
        return type;
    }

    /** The user id of whoever started the audit; the finished-report notification goes to them. */
    public String getRequestedBy() {
        return requestedBy;
    }

    public List<String> getAppRoots() {
        return appRoots;
    }

    public List<String> getContentRoots() {
        return contentRoots;
    }

    public List<String> getConfRoots() {
        return confRoots;
    }

    /** Resource types of individual components to report on; empty means all components in scope. */
    public List<String> getComponents() {
        return components;
    }

    /** Paths of individual templates to report on; empty means all templates in scope. */
    public List<String> getTemplates() {
        return templates;
    }

    public boolean isIncludeFragments() {
        return includeFragments;
    }

    public int getDuplicateThreshold() {
        return duplicateThreshold;
    }

    /** Simple values only (String, String[], Boolean, Integer): safe to store as Sling job properties. */
    public Map<String, Object> toJobProperties() {
        Map<String, Object> props = new LinkedHashMap<String, Object>();
        props.put(KEY_TYPE, type.getId());
        props.put(KEY_REQUESTED_BY, requestedBy);
        props.put(KEY_APP_ROOTS, appRoots.toArray(new String[0]));
        props.put(KEY_CONTENT_ROOTS, contentRoots.toArray(new String[0]));
        props.put(KEY_CONF_ROOTS, confRoots.toArray(new String[0]));
        props.put(KEY_COMPONENTS, components.toArray(new String[0]));
        props.put(KEY_TEMPLATES, templates.toArray(new String[0]));
        props.put(KEY_FRAGMENTS, Boolean.valueOf(includeFragments));
        props.put(KEY_THRESHOLD, Integer.valueOf(duplicateThreshold));
        return props;
    }

    /**
     * Rebuilds a request from job properties, re-validating everything: a job node is repository content and must
     * not be trusted just because this class wrote it.
     *
     * @throws IllegalArgumentException if the properties do not describe a valid request
     */
    public static AuditRequest fromJobProperties(Map<String, Object> props) {
        Object rawType = props.get(KEY_TYPE);
        if (rawType == null) {
            throw new IllegalArgumentException("Missing " + KEY_TYPE);
        }
        Builder b = builder(AnalysisType.fromId(String.valueOf(rawType)), asString(props.get(KEY_REQUESTED_BY)));
        for (String value : asStrings(props.get(KEY_APP_ROOTS))) {
            b.appRoot(value);
        }
        for (String value : asStrings(props.get(KEY_CONTENT_ROOTS))) {
            b.contentRoot(value);
        }
        for (String value : asStrings(props.get(KEY_CONF_ROOTS))) {
            b.confRoot(value);
        }
        for (String value : asStrings(props.get(KEY_COMPONENTS))) {
            b.component(value);
        }
        for (String value : asStrings(props.get(KEY_TEMPLATES))) {
            b.template(value);
        }
        Object fragments = props.get(KEY_FRAGMENTS);
        if (fragments != null) {
            b.includeFragments(Boolean.parseBoolean(String.valueOf(fragments)));
        }
        Object threshold = props.get(KEY_THRESHOLD);
        if (threshold != null) {
            try {
                b.duplicateThreshold(Integer.parseInt(String.valueOf(threshold)));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Duplicate threshold is not a number: " + threshold);
            }
        }
        return b.build();
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static List<String> asStrings(Object value) {
        List<String> out = new ArrayList<String>();
        if (value == null) {
            return out;
        }
        if (value instanceof Object[]) {
            for (Object item : (Object[]) value) {
                if (item != null) {
                    out.add(String.valueOf(item));
                }
            }
        } else if (value instanceof Iterable) {
            for (Object item : (Iterable<?>) value) {
                if (item != null) {
                    out.add(String.valueOf(item));
                }
            }
        } else {
            out.add(String.valueOf(value));
        }
        return out;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AuditRequest)) {
            return false;
        }
        AuditRequest that = (AuditRequest) o;
        return type == that.type
                && includeFragments == that.includeFragments
                && duplicateThreshold == that.duplicateThreshold
                && Objects.equals(requestedBy, that.requestedBy)
                && appRoots.equals(that.appRoots)
                && contentRoots.equals(that.contentRoots)
                && confRoots.equals(that.confRoots)
                && components.equals(that.components)
                && templates.equals(that.templates);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, requestedBy, appRoots, contentRoots, confRoots, components, templates,
                includeFragments, duplicateThreshold);
    }

    @Override
    public String toString() {
        return "AuditRequest{type=" + type.getId() + ", requestedBy=" + requestedBy + ", appRoots=" + appRoots
                + ", contentRoots=" + contentRoots + ", confRoots=" + confRoots + ", components=" + components
                + ", templates=" + templates + ", includeFragments=" + includeFragments
                + ", duplicateThreshold=" + duplicateThreshold + '}';
    }

    /** Collects values; {@link #build()} validates them all at once and reports every problem. */
    public static final class Builder {
        private final AnalysisType type;
        private final String requestedBy;
        private final List<String> appRoots = new ArrayList<String>();
        private final List<String> contentRoots = new ArrayList<String>();
        private final List<String> confRoots = new ArrayList<String>();
        private final List<String> components = new ArrayList<String>();
        private final List<String> templates = new ArrayList<String>();
        private boolean includeFragments = true;
        private int duplicateThreshold = DEFAULT_DUPLICATE_THRESHOLD;
        private final List<String> errors = new ArrayList<String>();

        private Builder(AnalysisType type, String requestedBy) {
            this.type = type;
            this.requestedBy = requestedBy == null ? null : requestedBy.trim();
        }

        public Builder appRoot(String path) {
            addPath(appRoots, "App root", path);
            return this;
        }

        public Builder contentRoot(String path) {
            addPath(contentRoots, "Content root", path);
            return this;
        }

        public Builder confRoot(String path) {
            addPath(confRoots, "Conf root", path);
            return this;
        }

        public Builder component(String resourceType) {
            addPath(components, "Component", resourceType, false);
            return this;
        }

        public Builder template(String path) {
            addPath(templates, "Template", path);
            return this;
        }

        public Builder includeFragments(boolean include) {
            this.includeFragments = include;
            return this;
        }

        public Builder duplicateThreshold(int threshold) {
            this.duplicateThreshold = threshold;
            return this;
        }

        private void addPath(List<String> target, String what, String raw) {
            addPath(target, what, raw, true);
        }

        /** @param absolute true when the value must be an absolute repository path */
        private void addPath(List<String> target, String what, String raw, boolean absolute) {
            if (raw == null || raw.trim().isEmpty()) {
                errors.add(what + " is empty");
                return;
            }
            String value = raw.trim();
            if (value.length() > MAX_LENGTH) {
                errors.add(what + " is longer than " + MAX_LENGTH + " characters");
                return;
            }
            if (absolute && !value.startsWith("/")) {
                errors.add(what + " must be an absolute path: " + value);
                return;
            }
            if (hasUnsafeCharacters(value)) {
                errors.add(what + " contains characters that are not allowed: " + value);
                return;
            }
            String normalized = absolute && value.length() > 1 && value.endsWith("/")
                    ? value.substring(0, value.length() - 1)
                    : value;
            for (String segment : normalized.split("/", -1)) {
                if (segment.equals("..") || segment.equals(".")) {
                    errors.add(what + " must not contain '.' or '..' segments: " + value);
                    return;
                }
            }
            if (absolute && normalized.contains("//")) {
                errors.add(what + " must not contain empty segments: " + value);
                return;
            }
            if (target.size() >= MAX_ENTRIES) {
                errors.add("More than " + MAX_ENTRIES + " values for " + what.toLowerCase());
                return;
            }
            if (!target.contains(normalized)) {
                target.add(normalized);
            }
        }

        private static boolean hasUnsafeCharacters(String value) {
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (c < 0x20 || c == 0x7f || c == '\\' || c == '*' || c == '[' || c == ']' || c == '|') {
                    return true;
                }
            }
            return false;
        }

        /** @throws IllegalArgumentException listing every problem found */
        public AuditRequest build() {
            List<String> problems = new ArrayList<String>(errors);
            if (type == null) {
                problems.add("Analysis type is required");
            }
            if (requestedBy == null || requestedBy.isEmpty()) {
                problems.add("The requesting user is required");
            } else if (requestedBy.length() > 256) {
                problems.add("The requesting user id is too long");
            }
            if (duplicateThreshold < 0 || duplicateThreshold > 100) {
                problems.add("Duplicate threshold must be between 0 and 100");
            }
            if (appRoots.isEmpty() && contentRoots.isEmpty() && confRoots.isEmpty()) {
                problems.add("Choose at least one app, content or conf root to analyse");
            }
            if (!problems.isEmpty()) {
                throw new IllegalArgumentException(join(problems));
            }
            return new AuditRequest(this);
        }

        private static String join(List<String> items) {
            StringBuilder sb = new StringBuilder();
            for (String item : items) {
                if (sb.length() > 0) {
                    sb.append("; ");
                }
                sb.append(item);
            }
            return sb.toString();
        }
    }
}
