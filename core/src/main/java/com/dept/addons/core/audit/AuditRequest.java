package com.dept.addons.core.audit;

import com.dept.addons.core.common.repository.PlatformFolders;
import com.dept.addons.core.common.validation.PathPolicy;
import com.dept.addons.core.common.validation.ProjectNames;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * An immutable, validated request to run an audit. The console, the servlet and the prepare job all build it, so the same
 * rules hold at every entry point. It is stored on the run record ({@link #toProperties()}) and is validated again
 * when read back, because a record is repository content.
 *
 * <p>These are the rules that need no repository. That folders and projects exist, and how many components they hold, is
 * checked against the repository before a run starts.
 */
public final class AuditRequest {

    static final int MAX_TEMPLATES = 200;
    static final int MAX_GROUPS = 50;
    static final int MAX_TEXT = 100;
    private static final String XF_ROOT = "/content/experience-fragments";

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,99}");
    private static final Pattern USER = Pattern.compile("[^\\p{Cntrl}]{1,256}");

    static final String KEY_FOCUS = "audit.focus";
    static final String KEY_REQUESTED_BY = "audit.requestedBy";
    static final String KEY_PROJECTS = "audit.projects";
    static final String KEY_CONTENT_ROOTS = "audit.contentRoots";
    static final String KEY_XF_ROOTS = "audit.experienceFragmentRoots";
    static final String KEY_LEAVE_OUT = "audit.leaveOutFolders";
    static final String KEY_SAMPLE = "audit.sampleFolders";
    static final String KEY_INCLUDE_XF = "audit.includeExperienceFragments";
    static final String KEY_COMPONENTS = "audit.components";
    static final String KEY_GROUPS = "audit.componentGroups";
    static final String KEY_TEMPLATES = "audit.templates";
    static final String KEY_PAGE_STATUS = "audit.pageStatus";

    private final AuditFocus focus;
    private final String requestedBy;
    private final List<String> projects;
    private final List<String> contentRoots;
    private final List<String> experienceFragmentRoots;
    private final List<String> leaveOutFolders;
    private final List<String> sampleFolders;
    private final boolean includeExperienceFragments;
    private final List<String> components;
    private final List<String> componentGroups;
    private final List<String> templates;
    private final PageStatusFilter pageStatus;

    private AuditRequest(Builder b) {
        this.focus = b.focus;
        this.requestedBy = b.requestedBy;
        this.projects = copy(b.projects);
        this.contentRoots = copy(b.contentRoots);
        this.experienceFragmentRoots = copy(b.experienceFragmentRoots);
        this.leaveOutFolders = copy(b.leaveOutFolders);
        this.sampleFolders = copy(b.sampleFolders);
        this.includeExperienceFragments = b.usesExperienceFragments();
        this.components = copy(b.components);
        this.componentGroups = copy(b.componentGroups);
        this.templates = copy(b.templates);
        this.pageStatus = b.pageStatus;
    }

    private static List<String> copy(List<String> source) {
        return Collections.unmodifiableList(new ArrayList<String>(source));
    }

    public static Builder builder(AuditFocus focus, String requestedBy) {
        return new Builder(focus, requestedBy);
    }

    public AuditFocus getFocus() {
        return focus;
    }

    /** Who started the run; the notification goes to them. */
    public String getRequestedBy() {
        return requestedBy;
    }

    /** Folder names under /apps, one to four of them. */
    public List<String> getProjects() {
        return projects;
    }

    public List<String> getContentRoots() {
        return contentRoots;
    }

    public List<String> getExperienceFragmentRoots() {
        return experienceFragmentRoots;
    }

    /** Folders inside the chosen ones that are not read at all. */
    public List<String> getLeaveOutFolders() {
        return leaveOutFolders;
    }

    /** Folders of generated pages inside the chosen site folders: only a few of their pages are read. */
    public List<String> getSampleFolders() {
        return sampleFolders;
    }

    public boolean isIncludeExperienceFragments() {
        return includeExperienceFragments;
    }

    /** Resource types to report on; empty means every component of the projects. */
    public List<String> getComponents() {
        return components;
    }

    public List<String> getComponentGroups() {
        return componentGroups;
    }

    /** Template paths to report on; empty means every template. */
    public List<String> getTemplates() {
        return templates;
    }

    public PageStatusFilter getPageStatus() {
        return pageStatus;
    }

    /** The stages of a run that reads the repository; see {@code AuditRun#getPlan} for the stages of a stored run. */
    public List<AuditStage> plan() {
        return focus.plan(includeExperienceFragments);
    }

    /** True when both ask for the same results, whoever asks and in whatever order the values were chosen. */
    public boolean sameQuestion(AuditRequest other) {
        return other != null && focus == other.focus && includeExperienceFragments == other.includeExperienceFragments
                && pageStatus == other.pageStatus && sameValues(projects, other.projects)
                && sameValues(contentRoots, other.contentRoots) && sameValues(experienceFragmentRoots, other.experienceFragmentRoots)
                && sameValues(leaveOutFolders, other.leaveOutFolders) && sameValues(sampleFolders, other.sampleFolders)
                && sameValues(components, other.components) && sameValues(componentGroups, other.componentGroups)
                && sameValues(templates, other.templates);
    }

    private static boolean sameValues(List<String> a, List<String> b) {
        return new HashSet<String>(a).equals(new HashSet<String>(b));
    }

    /** Simple values only, so they can be stored as repository properties. */
    public Map<String, Object> toProperties() {
        Map<String, Object> props = new LinkedHashMap<String, Object>();
        props.put(KEY_FOCUS, focus.getId());
        props.put(KEY_REQUESTED_BY, requestedBy);
        props.put(KEY_PROJECTS, projects.toArray(new String[0]));
        props.put(KEY_CONTENT_ROOTS, contentRoots.toArray(new String[0]));
        props.put(KEY_XF_ROOTS, experienceFragmentRoots.toArray(new String[0]));
        props.put(KEY_LEAVE_OUT, leaveOutFolders.toArray(new String[0]));
        props.put(KEY_SAMPLE, sampleFolders.toArray(new String[0]));
        props.put(KEY_INCLUDE_XF, Boolean.valueOf(includeExperienceFragments));
        props.put(KEY_COMPONENTS, components.toArray(new String[0]));
        props.put(KEY_GROUPS, componentGroups.toArray(new String[0]));
        props.put(KEY_TEMPLATES, templates.toArray(new String[0]));
        props.put(KEY_PAGE_STATUS, pageStatus.getId());
        return props;
    }

    /**
     * Rebuilds a request from stored properties, validating everything again.
     *
     * @throws IllegalArgumentException if the properties do not describe a valid request
     */
    public static AuditRequest fromProperties(Map<String, Object> props, AuditLimits limits) {
        Builder b = builder(AuditFocus.fromId(text(props.get(KEY_FOCUS))), text(props.get(KEY_REQUESTED_BY)));
        for (String value : texts(props.get(KEY_PROJECTS))) {
            b.project(value);
        }
        for (String value : texts(props.get(KEY_CONTENT_ROOTS))) {
            b.contentRoot(value);
        }
        for (String value : texts(props.get(KEY_XF_ROOTS))) {
            b.experienceFragmentRoot(value);
        }
        for (String value : texts(props.get(KEY_LEAVE_OUT))) {
            b.leaveOutFolder(value);
        }
        for (String value : texts(props.get(KEY_SAMPLE))) {
            b.sampleFolder(value);
        }
        b.includeExperienceFragments(Boolean.parseBoolean(text(props.get(KEY_INCLUDE_XF))));
        for (String value : texts(props.get(KEY_COMPONENTS))) {
            b.component(value);
        }
        for (String value : texts(props.get(KEY_GROUPS))) {
            b.componentGroup(value);
        }
        for (String value : texts(props.get(KEY_TEMPLATES))) {
            b.template(value);
        }
        Object status = props.get(KEY_PAGE_STATUS);
        if (status != null) {
            b.pageStatus(PageStatusFilter.fromId(text(status)));
        }
        return b.build(limits);
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static List<String> texts(Object value) {
        List<String> out = new ArrayList<String>();
        if (value instanceof Object[]) {
            for (Object item : (Object[]) value) {
                out.add(text(item));
            }
        } else if (value instanceof Iterable) {
            for (Object item : (Iterable<?>) value) {
                out.add(text(item));
            }
        } else if (value != null) {
            out.add(text(value));
        }
        return out;
    }

    /** Collects values; {@link #validate(AuditLimits)} reports every problem at once. */
    public static final class Builder {
        private final AuditFocus focus;
        private final String requestedBy;
        private final List<String> projects = new ArrayList<String>();
        private final List<String> contentRoots = new ArrayList<String>();
        private final List<String> experienceFragmentRoots = new ArrayList<String>();
        private final List<String> leaveOutFolders = new ArrayList<String>();
        private final List<String> sampleFolders = new ArrayList<String>();
        private boolean includeExperienceFragments;
        private final List<String> components = new ArrayList<String>();
        private final List<String> componentGroups = new ArrayList<String>();
        private final List<String> templates = new ArrayList<String>();
        private PageStatusFilter pageStatus = PageStatusFilter.ALL;

        private Builder(AuditFocus focus, String requestedBy) {
            this.focus = focus;
            this.requestedBy = requestedBy == null ? "" : requestedBy.trim();
        }

        public Builder project(String name) {
            return add(projects, name);
        }

        public Builder contentRoot(String path) {
            return add(contentRoots, path);
        }

        public Builder experienceFragmentRoot(String path) {
            return add(experienceFragmentRoots, path);
        }

        /** A folder inside a chosen folder that is not read at all. */
        public Builder leaveOutFolder(String path) {
            return add(leaveOutFolders, path);
        }

        /** A folder of generated pages inside a chosen site folder: a few of its pages stand for all of them. */
        public Builder sampleFolder(String path) {
            return add(sampleFolders, path);
        }

        public Builder includeExperienceFragments(boolean include) {
            this.includeExperienceFragments = include;
            return this;
        }

        public Builder component(String resourceType) {
            return add(components, resourceType);
        }

        public Builder componentGroup(String group) {
            return add(componentGroups, group);
        }

        public Builder template(String path) {
            return add(templates, path);
        }

        public Builder pageStatus(PageStatusFilter status) {
            this.pageStatus = status == null ? PageStatusFilter.ALL : status;
            return this;
        }

        private Builder add(List<String> target, String value) {
            String trimmed = value == null ? "" : value.trim();
            if (!target.contains(trimmed)) {
                target.add(trimmed);
            }
            return this;
        }

        private boolean usesExperienceFragments() {
            return focus == AuditFocus.EXPERIENCE_FRAGMENTS || (focus == AuditFocus.COMPLETE && includeExperienceFragments);
        }

        /** Every problem with the request; empty when it may run. */
        public List<ValidationIssue> validate(AuditLimits limits) {
            List<ValidationIssue> issues = new ArrayList<ValidationIssue>();
            if (focus == null) {
                issue(issues, "focus", "required", "Choose what you want to know.");
                return issues;
            }
            if (!USER.matcher(requestedBy).matches()) {
                issue(issues, "requestedBy", "invalid", "The requesting user is missing.");
            }
            checkProjects(issues);
            checkFolders(issues, limits);
            checkSkippedFolders(issues, limits);
            checkComponentFilters(issues, limits);
            checkTemplates(issues);
            if (!focus.readsContent() && pageStatus != PageStatusFilter.ALL) {
                notApplicable(issues, "pageStatus", "The page status");
            }
            return issues;
        }

        private void checkProjects(List<ValidationIssue> issues) {
            if (projects.isEmpty()) {
                issue(issues, "projects", "required", "Choose at least one project.");
            }
            if (projects.size() > AuditLimits.MAX_PROJECTS) {
                issue(issues, "projects", "too-many", "Choose at most " + AuditLimits.MAX_PROJECTS + " projects for one run.");
            }
            for (String project : projects) {
                if (!ProjectNames.isValid(project) || PlatformFolders.isPlatform(project)) {
                    issue(issues, "projects", "invalid", "'" + project + "' is not a project that can be audited.");
                }
            }
        }

        private void checkFolders(List<ValidationIssue> issues, AuditLimits limits) {
            if (!focus.readsContent()) {
                if (!contentRoots.isEmpty()) {
                    notApplicable(issues, "contentRoots", "A site folder");
                }
            } else if (contentRoots.isEmpty()) {
                issue(issues, "contentRoots", "required", "Choose at least one site folder.");
            }
            for (String path : contentRoots) {
                String problem = PathPolicy.check(path, PathPolicy.Kind.CONTENT);
                if (problem != null) {
                    issue(issues, "contentRoots", "invalid", problem);
                } else if (PathPolicy.isUnder(path, XF_ROOT)) {
                    issue(issues, "contentRoots", "invalid", "This is an Experience Fragment folder. Choose it in the Experience Fragments field.");
                }
            }
            checkOverlap(issues, "contentRoots", contentRoots);

            if (usesExperienceFragments()) {
                if (experienceFragmentRoots.isEmpty()) {
                    issue(issues, "experienceFragmentRoots", "required", "Choose at least one Experience Fragment folder.");
                }
            } else if (!experienceFragmentRoots.isEmpty()) {
                notApplicable(issues, "experienceFragmentRoots", "An Experience Fragment folder");
            }
            for (String path : experienceFragmentRoots) {
                String problem = PathPolicy.check(path, PathPolicy.Kind.CONTENT);
                if (problem != null) {
                    issue(issues, "experienceFragmentRoots", "invalid", problem);
                } else if (!path.startsWith(XF_ROOT + "/")) {
                    issue(issues, "experienceFragmentRoots", "invalid", "The folder must be inside " + XF_ROOT + ".");
                }
            }
            checkOverlap(issues, "experienceFragmentRoots", experienceFragmentRoots);

            if (contentRoots.size() + experienceFragmentRoots.size() > limits.folders) {
                issue(issues, "contentRoots", "too-many", "Choose at most " + limits.folders + " folders for one run.");
            }
        }

        /** The folders to leave out and to read as a sample: each strictly inside a chosen folder, none inside another. */
        private void checkSkippedFolders(List<ValidationIssue> issues, AuditLimits limits) {
            if (leaveOutFolders.isEmpty() && sampleFolders.isEmpty()) {
                return;
            }
            if (!focus.readsContent()) {
                if (!leaveOutFolders.isEmpty()) {
                    notApplicable(issues, "leaveOutFolders", "A folder to leave out");
                }
                if (!sampleFolders.isEmpty()) {
                    notApplicable(issues, "sampleFolders", "A folder to read as a sample");
                }
                return;
            }
            if (leaveOutFolders.size() + sampleFolders.size() > limits.folders) {
                issue(issues, "leaveOutFolders", "too-many",
                        "Choose at most " + limits.folders + " folders to leave out or to read as a sample.");
            }
            for (String path : leaveOutFolders) {
                checkInside(issues, "leaveOutFolders", path, true);
            }
            for (String path : sampleFolders) {
                checkInside(issues, "sampleFolders", path, false);
            }
            for (String outer : leaveOutFolders) {
                for (String inner : leaveOutFolders) {
                    inside(issues, "leaveOutFolders", outer, inner);
                }
                for (String inner : sampleFolders) {
                    inside(issues, "sampleFolders", outer, inner);
                    inside(issues, "leaveOutFolders", inner, outer);
                }
            }
            for (String outer : sampleFolders) {
                for (String inner : sampleFolders) {
                    inside(issues, "sampleFolders", outer, inner);
                }
                if (leaveOutFolders.contains(outer)) {
                    issue(issues, "sampleFolders", "overlap", outer + " is in both lists.");
                }
            }
        }

        private static void inside(List<ValidationIssue> issues, String field, String outer, String inner) {
            if (!outer.isEmpty() && !inner.isEmpty() && PathPolicy.isUnder(inner, outer)) {
                if (outer.equals(inner)) {
                    // the same folder in the same list is one folder; in two lists it is a contradiction
                    return;
                }
                issue(issues, field, "overlap", inner + " is already inside " + outer + ".");
            }
        }

        private void checkInside(List<ValidationIssue> issues, String field, String path, boolean fragmentsToo) {
            String problem = PathPolicy.check(path, PathPolicy.Kind.CONTENT);
            if (problem != null) {
                issue(issues, field, "invalid", problem);
                return;
            }
            boolean inFragments = PathPolicy.isUnder(path, XF_ROOT);
            for (String root : contentRoots) {
                if (path.equals(root)) {
                    issue(issues, field, "invalid", path + " is a chosen folder itself. Remove that folder from Site folders instead.");
                    return;
                }
                if (PathPolicy.isUnder(path, root)) {
                    return;
                }
            }
            if (fragmentsToo) {
                for (String root : experienceFragmentRoots) {
                    if (path.equals(root)) {
                        issue(issues, field, "invalid", path + " is a chosen folder itself. Remove that folder from the Experience Fragment folders instead.");
                        return;
                    }
                    if (PathPolicy.isUnder(path, root)) {
                        return;
                    }
                }
            }
            if (inFragments && !fragmentsToo) {
                issue(issues, field, "invalid", path + " is inside an Experience Fragment folder. Only site folders can be read as a sample.");
            } else {
                issue(issues, field, "invalid", path + " is not inside a chosen folder.");
            }
        }

        private void checkComponentFilters(List<ValidationIssue> issues, AuditLimits limits) {
            boolean applies = focus == AuditFocus.COMPONENT_USAGE || focus == AuditFocus.CODE_HEALTH;
            if (!applies) {
                if (!components.isEmpty()) {
                    notApplicable(issues, "components", "A component filter");
                }
                if (!componentGroups.isEmpty()) {
                    notApplicable(issues, "componentGroups", "A component group filter");
                }
                return;
            }
            if (components.size() > limits.components) {
                issue(issues, "components", "too-many", "Choose at most " + limits.components + " components.");
            }
            for (String type : components) {
                if (!isComponentOfASelectedProject(type)) {
                    issue(issues, "components", "invalid", "'" + type + "' is not a component of a selected project.");
                }
            }
            if (componentGroups.size() > MAX_GROUPS) {
                issue(issues, "componentGroups", "too-many", "Choose at most " + MAX_GROUPS + " groups.");
            }
            for (String group : componentGroups) {
                if (group.isEmpty() || group.length() > MAX_TEXT || hasControlCharacter(group)) {
                    issue(issues, "componentGroups", "invalid", "A component group name is empty or not usable.");
                }
            }
        }

        private boolean isComponentOfASelectedProject(String type) {
            String[] parts = type.split("/", -1);
            if (parts.length < 3 || !projects.contains(parts[0]) || !"components".equals(parts[1])) {
                return false;
            }
            for (String part : parts) {
                if (!NAME.matcher(part).matches()) {
                    return false;
                }
            }
            return true;
        }

        private void checkTemplates(List<ValidationIssue> issues) {
            if (templates.isEmpty()) {
                return;
            }
            if (focus != AuditFocus.TEMPLATE_USAGE) {
                notApplicable(issues, "templates", "A template filter");
                return;
            }
            if (templates.size() > MAX_TEMPLATES) {
                issue(issues, "templates", "too-many", "Choose at most " + MAX_TEMPLATES + " templates.");
            }
            for (String path : templates) {
                boolean editable = PathPolicy.check(path, PathPolicy.Kind.CONF) == null && path.contains("/settings/wcm/templates/");
                if (!editable && !isStaticTemplate(path)) {
                    issue(issues, "templates", "invalid", "'" + path + "' is not a template of a selected project.");
                }
            }
        }

        private boolean isStaticTemplate(String path) {
            String[] parts = path.split("/", -1);
            if (parts.length < 5 || !parts[0].isEmpty() || !"apps".equals(parts[1]) || !projects.contains(parts[2])
                    || !"templates".equals(parts[3])) {
                return false;
            }
            for (int i = 4; i < parts.length; i++) {
                if (!NAME.matcher(parts[i]).matches()) {
                    return false;
                }
            }
            return true;
        }

        private static void checkOverlap(List<ValidationIssue> issues, String field, List<String> paths) {
            for (String outer : paths) {
                for (String inner : paths) {
                    if (!outer.equals(inner) && !outer.isEmpty() && PathPolicy.isUnder(inner, outer)) {
                        issue(issues, field, "overlap", inner + " is already inside " + outer + ".");
                    }
                }
            }
        }

        private static boolean hasControlCharacter(String value) {
            for (int i = 0; i < value.length(); i++) {
                if (Character.isISOControl(value.charAt(i))) {
                    return true;
                }
            }
            return false;
        }

        private static void notApplicable(List<ValidationIssue> issues, String field, String what) {
            issue(issues, field, "not-applicable", what + " does not apply to this focus.");
        }

        private static void issue(List<ValidationIssue> issues, String field, String code, String message) {
            issues.add(new ValidationIssue(field, code, message));
        }

        /** @throws InvalidAuditRequestException listing every problem found */
        public AuditRequest build(AuditLimits limits) {
            List<ValidationIssue> issues = validate(limits);
            if (!issues.isEmpty()) {
                throw new InvalidAuditRequestException(issues);
            }
            return new AuditRequest(this);
        }
    }
}
