package com.dept.addons.core.audit.web;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditPreflight;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.common.validation.PathPolicy;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ValueMap;

/**
 * What the console says under each folder of a new audit, and which existing folders it suggests instead. The rules and their
 * words are the ones a start is checked with ({@link AuditRequest} and {@link AuditPreflight}), asked for one folder at a
 * time. Everything is read with the caller's resolver, so nobody learns about folders they cannot read, and one request never
 * looks at more than {@value #BUDGET} resources.
 */
final class FolderAdvisor {

    static final String CONTENT = "contentRoots";
    static final String FRAGMENTS = "experienceFragmentRoots";
    static final String LEAVE_OUT = "leaveOutFolders";
    static final String SAMPLE = "sampleFolders";
    static final String XF_ROOT = "/content/experience-fragments";
    static final String DAM = "Assets (DAM) cannot be audited. Choose a folder that holds pages.";

    static final String OK = "ok";
    static final String WARNING = "warning";
    static final String ERROR = "error";

    static final int BUDGET = 1500;
    private static final int SUGGESTIONS = 3;
    private static final int PAGE_SEARCH = 60;
    private static final int PAGE_DEPTH = 4;
    private static final double SIMILAR = 0.5;
    /** Folders of /content that belong to AEM or to this add-on and hold no site. */
    private static final Set<String> PLATFORM = new HashSet<String>(Arrays.asList("dam", "experience-fragments", "launches",
            "projects", "campaigns", "communities", "community-components", "usergenerated", "forms", "screens", "catalogs",
            "phonegap", "dept-addons"));

    /** One folder as the console shows it. */
    static final class Check {
        final String field;
        final String path;
        String state = OK;
        String code = "";
        String message = "";
        final List<Suggestion> suggestions = new ArrayList<Suggestion>();

        private Check(String field, String path) {
            this.field = field;
            this.path = path;
        }

        private Check set(String newState, String newCode, String newMessage) {
            state = newState;
            code = newCode;
            message = newMessage;
            return this;
        }

        Map<String, Object> toMap() {
            Map<String, Object> out = Responses.body();
            out.put("field", field);
            out.put("path", path);
            out.put("state", state);
            out.put("message", message);
            out.put("suggestions", maps(suggestions));
            return out;
        }
    }

    /** An existing folder that may be the one meant. */
    static final class Suggestion {
        final String path;
        /** The list it belongs to, when that is not the one that was being filled. */
        final String field;
        final String reason;
        private final double score;

        private Suggestion(String path, String field, String reason, double score) {
            this.path = path;
            this.field = field;
            this.reason = reason;
            this.score = score;
        }
    }

    static List<Object> maps(List<Suggestion> suggestions) {
        List<Object> out = new ArrayList<Object>();
        for (Suggestion suggestion : suggestions) {
            Map<String, Object> one = Responses.body();
            one.put("path", suggestion.path);
            one.put("field", suggestion.field);
            one.put("reason", suggestion.reason);
            out.add(one);
        }
        return out;
    }

    private final ResourceResolver caller;
    private final List<String> projects;
    private int budget = BUDGET;

    /** @param projects the chosen projects */
    FolderAdvisor(ResourceResolver caller, List<String> projects) {
        this.caller = caller;
        this.projects = projects;
    }

    // ------------------------------------------------------------- one folder

    /**
     * Each folder of one list with what is wrong with it, or what it is.
     *
     * @param field {@link #CONTENT} or {@link #FRAGMENTS}
     * @param known every project the caller can read, to say when a folder looks like another project's
     */
    List<Check> check(String field, List<String> paths, List<String> known) {
        List<Check> checks = new ArrayList<Check>();
        Set<String> seen = new HashSet<String>();
        for (String sent : paths) {
            String path = sent == null ? "" : sent.trim();
            Check check = new Check(field, path);
            checks.add(check);
            if (!seen.add(path)) {
                check.set(WARNING, "duplicate", "This folder is in the list twice; it is read once.");
                continue;
            }
            String rule = ruleProblem(field, path);
            if (rule != null) {
                check.set(ERROR, "invalid", rule);
                suggest(check);
                continue;
            }
            String missing = missingProblem(field, path);
            if (missing != null) {
                check.set(ERROR, "not-found", missing);
                suggest(check);
                continue;
            }
            String overlap = overlapProblem(field, path, paths);
            if (overlap != null) {
                check.set(ERROR, "overlap", overlap);
                continue;
            }
            describe(check, caller.getResource(path), known);
        }
        return checks;
    }

    /**
     * Each folder of a list of folders to leave out or to read as a sample: the problems the request found with it, or that it
     * does not exist, or that it is fine. These lists have no suggestions: the folder is one the person knows.
     *
     * @param issues what the request's rules said about the whole request
     */
    List<Check> checkSkipped(String field, List<String> paths, List<ValidationIssue> issues) {
        List<Check> checks = new ArrayList<Check>();
        Set<String> seen = new HashSet<String>();
        for (String sent : paths) {
            String path = sent == null ? "" : sent.trim();
            Check check = new Check(field, path);
            checks.add(check);
            if (!seen.add(path)) {
                check.set(WARNING, "duplicate", "This folder is in the list twice; it is used once.");
                continue;
            }
            ValidationIssue found = null;
            for (ValidationIssue issue : issues) {
                if (field.equals(issue.field) && !path.isEmpty() && issue.message.startsWith(path + " ")) {
                    found = issue;
                    break;
                }
            }
            if (found != null) {
                check.set(ERROR, found.code, found.message);
            } else if (path.isEmpty()) {
                check.set(OK, "", "");
            } else if (PathPolicy.check(path, PathPolicy.Kind.CONTENT) != null) {
                check.set(ERROR, "invalid", PathPolicy.check(path, PathPolicy.Kind.CONTENT));
            } else if (caller.getResource(path) == null) {
                check.set(ERROR, "not-found", path + " does not exist, or you may not read it.");
            } else {
                check.set(OK, "", "Folder found");
            }
        }
        return checks;
    }

    private static AuditRequest.Builder probe(String field) {
        // a request that is in order apart from what is added to it, so that only the folder's own problems remain
        AuditRequest.Builder builder = AuditRequest.builder(AuditFocus.COMPLETE, "console").project("probe");
        return CONTENT.equals(field) ? builder : builder.contentRoot("/content/probe").includeExperienceFragments(true);
    }

    private static AuditRequest.Builder add(AuditRequest.Builder builder, String field, String path) {
        return CONTENT.equals(field) ? builder.contentRoot(path) : builder.experienceFragmentRoot(path);
    }

    /** What the request's own rules say about this folder, or null. */
    private static String ruleProblem(String field, String path) {
        if (PathPolicy.isUnder(path, "/content/dam")) {
            return DAM;
        }
        for (ValidationIssue issue : add(probe(field), field, path).validate(AuditLimits.DEFAULTS)) {
            if (field.equals(issue.field) && "invalid".equals(issue.code)) {
                return issue.message;
            }
        }
        return null;
    }

    private String missingProblem(String field, String path) {
        AuditRequest request = add(probe(field), field, path).build(AuditLimits.DEFAULTS);
        for (ValidationIssue issue : AuditPreflight.check(caller, request, AuditLimits.DEFAULTS)) {
            // the probe's own folder is none of the person's business
            if (field.equals(issue.field) && issue.message.startsWith(path + " ")) {
                return issue.message;
            }
        }
        return null;
    }

    private static String overlapProblem(String field, String path, List<String> paths) {
        for (String other : paths) {
            String outer = other == null ? "" : other.trim();
            if (outer.isEmpty() || outer.equals(path) || !PathPolicy.isUnder(path, outer)) {
                continue;
            }
            for (ValidationIssue issue : add(add(probe(field), field, outer), field, path).validate(AuditLimits.DEFAULTS)) {
                if (field.equals(issue.field) && "overlap".equals(issue.code)) {
                    return issue.message;
                }
            }
        }
        return null;
    }

    /** A folder that may be used: its title, or a hint that it may not be the one meant. Hints never block a run. */
    private void describe(Check check, Resource folder, List<String> known) {
        Resource content = folder.getChild("jcr:content");
        String title = content == null ? folder.getValueMap().get("jcr:title", String.class)
                : content.getValueMap().get("jcr:title", String.class);
        if (!holdsAPage(folder)) {
            check.set(WARNING, "no-pages", CONTENT.equals(check.field) ? "No pages were found in this folder."
                    : "No Experience Fragments were found in this folder.");
            return;
        }
        if (CONTENT.equals(check.field)) {
            Set<String> users = projectsUsedBy(folder, known);
            if (!users.isEmpty() && Collections.disjoint(users, projects)) {
                check.set(WARNING, "other-project", "Pages here use the components of " + String.join(", ", users)
                        + ", not of a selected project.");
                return;
            }
        }
        check.set(OK, "", title == null || title.trim().isEmpty() ? "Folder found" : "Found: " + title.trim());
    }

    private boolean holdsAPage(Resource folder) {
        List<Resource> level = Collections.singletonList(folder);
        int looked = 0;
        for (int depth = 0; depth <= PAGE_DEPTH && !level.isEmpty(); depth++) {
            List<Resource> next = new ArrayList<Resource>();
            for (Resource resource : level) {
                if (isPage(resource)) {
                    return true;
                }
                for (Resource child : resource.getChildren()) {
                    // a folder too large to search is not called empty
                    if (++looked > PAGE_SEARCH) {
                        return true;
                    }
                    if (usable(child)) {
                        next.add(child);
                    }
                }
            }
            level = next;
        }
        return false;
    }

    private static boolean isPage(Resource resource) {
        return "cq:Page".equals(resource.getValueMap().get("jcr:primaryType", String.class));
    }

    private static boolean usable(Resource resource) {
        String name = resource.getName();
        return name.indexOf(':') < 0 && !name.startsWith(".")
                && !"nt:file".equals(resource.getValueMap().get("jcr:primaryType", String.class));
    }

    /** The children that could be a folder of a site, within the budget. */
    private List<Resource> children(Resource folder) {
        List<Resource> found = new ArrayList<Resource>();
        if (folder == null) {
            return found;
        }
        for (Resource child : folder.getChildren()) {
            if (budget <= 0) {
                break;
            }
            budget--;
            boolean platform = "/content".equals(folder.getPath()) && PLATFORM.contains(child.getName());
            if (!platform && usable(child)) {
                found.add(child);
            }
        }
        return found;
    }

    // ------------------------------------------------------------- which project a folder belongs to

    /** The known projects that this folder's own page, or its first pages, are built with. */
    private Set<String> projectsUsedBy(Resource folder, List<String> known) {
        Set<String> found = new LinkedHashSet<String>();
        evidence(folder, known, found);
        int pages = 0;
        for (Resource child : folder.getChildren()) {
            if (pages >= 3 || budget <= 0) {
                break;
            }
            budget--;
            if (usable(child)) {
                pages++;
                evidence(child, known, found);
            }
        }
        return found;
    }

    private static void evidence(Resource page, List<String> known, Set<String> found) {
        Resource content = page.getChild("jcr:content");
        if (content == null) {
            return;
        }
        ValueMap values = content.getValueMap();
        for (String property : new String[] {"sling:resourceType", "cq:template", "cq:conf", "cq:designPath"}) {
            String value = values.get(property, "");
            for (String project : known) {
                if (value.startsWith(project + "/") || value.startsWith("/apps/" + project + "/")
                        || value.equals("/conf/" + project) || value.startsWith("/conf/" + project + "/")
                        || value.endsWith("/designs/" + project)) {
                    found.add(project);
                }
            }
        }
    }

    // ------------------------------------------------------------- suggestions

    private static String base(String field) {
        return CONTENT.equals(field) ? "/content" : XF_ROOT;
    }

    private void suggest(Check check) {
        Map<String, Suggestion> found = new LinkedHashMap<String, Suggestion>();
        String path = tidy(check.path);
        if (path.isEmpty()) {
            return;
        }
        String base = base(check.field);
        if (CONTENT.equals(check.field) && PathPolicy.isUnder(path, XF_ROOT)) {
            if (!path.equals(XF_ROOT)) {
                offer(found, path, FRAGMENTS, "Add as an Experience Fragment folder", 2);
            }
            offer(found, "/content/" + lastName(path), null, "The site folder", 1.5);
        } else if (PathPolicy.isUnder(path, "/content/dam")) {
            for (String candidate = base + path.substring("/content/dam".length()); candidate.length() > base.length();
                    candidate = parent(candidate)) {
                offer(found, candidate, null, "Pages instead of assets", 1.5);
                if (!found.isEmpty()) {
                    break;
                }
            }
        } else if (FRAGMENTS.equals(check.field) && !PathPolicy.isUnder(path, XF_ROOT)) {
            String rest = PathPolicy.isUnder(path, "/content") ? path.substring("/content".length()) : path;
            offer(found, XF_ROOT + rest, null, "The fragment folder", 1.5);
        }
        if (!path.equals(check.path)) {
            offer(found, path, null, "Did you mean", 2);
        }
        if (found.size() < SUGGESTIONS) {
            closest(found, check.field, path);
        }
        Suggestion same = found.get(check.path);
        // the folder as typed is only a way out where it belongs in the other list
        if (same != null && same.field == null) {
            found.remove(check.path);
        }
        check.suggestions.addAll(best(found));
    }

    /** The typed path as it was probably meant: one leading slash, no trailing or double slashes, no spaces around names. */
    static String tidy(String path) {
        StringBuilder out = new StringBuilder();
        for (String part : path.replace('\\', '/').split("/")) {
            if (!part.trim().isEmpty() && !".".equals(part.trim()) && !"..".equals(part.trim())) {
                out.append('/').append(part.trim());
            }
        }
        String tidy = out.toString();
        return tidy.endsWith(".html") ? tidy.substring(0, tidy.length() - 5) : tidy;
    }

    /** Walks as far down the typed path as folders exist, then compares what is there with the first name that is not. */
    private void closest(Map<String, Suggestion> found, String field, String path) {
        String base = base(field);
        List<String> names = new ArrayList<String>();
        String rest = PathPolicy.isUnder(path, base) ? path.substring(base.length())
                : PathPolicy.isUnder(path, "/content") ? path.substring("/content".length()) : path;
        for (String name : rest.split("/")) {
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        Resource at = caller.getResource(base);
        if (at == null) {
            return;
        }
        int depth = 0;
        while (depth < names.size()) {
            Resource child = at.getChild(names.get(depth));
            boolean platform = base.equals("/content") && depth == 0 && PLATFORM.contains(names.get(depth));
            if (child == null || platform || !usable(child)) {
                break;
            }
            at = child;
            depth++;
        }
        if (depth == names.size()) {
            // all of it exists: the problem is elsewhere
            return;
        }
        String wanted = names.get(depth);
        for (Resource child : children(at)) {
            double score = similarity(wanted, child.getName());
            if (score >= SIMILAR) {
                Resource deeper = child;
                for (int i = depth + 1; i < names.size() && deeper.getChild(names.get(i)) != null; i++) {
                    deeper = deeper.getChild(names.get(i));
                }
                offer(found, deeper.getPath(), null, "Similar name", score);
            }
        }
        if (depth == 0) {
            // the name may be right and the folder one level further down
            for (Resource top : children(at)) {
                for (Resource child : children(top)) {
                    double score = similarity(wanted, child.getName());
                    if (score >= 0.75) {
                        offer(found, child.getPath(), null, "Similar name", score - 0.1);
                    }
                }
            }
        } else if (found.isEmpty()) {
            offer(found, at.getPath(), null, "The folder above", 0.4);
        }
    }

    private void offer(Map<String, Suggestion> found, String path, String field, String reason, double score) {
        // only folders that exist, that a start would accept, and never the whole fragment root
        if (PathPolicy.check(path, PathPolicy.Kind.CONTENT) != null || path.equals(XF_ROOT) || caller.getResource(path) == null) {
            return;
        }
        Suggestion before = found.get(path);
        if (before == null || before.score < score) {
            found.put(path, new Suggestion(path, field, reason, score));
        }
    }

    private static List<Suggestion> best(Map<String, Suggestion> found) {
        List<Suggestion> sorted = new ArrayList<Suggestion>(found.values());
        Collections.sort(sorted, new Comparator<Suggestion>() {
            @Override
            public int compare(Suggestion a, Suggestion b) {
                int byScore = Double.compare(b.score, a.score);
                return byScore != 0 ? byScore : a.path.compareTo(b.path);
            }
        });
        return sorted.size() > SUGGESTIONS ? new ArrayList<Suggestion>(sorted.subList(0, SUGGESTIONS)) : sorted;
    }

    /** Where a project's pages (or fragments) may live when it has no folder under its own name. */
    List<Suggestion> whereMayLive(String field, String project, List<String> known) {
        Map<String, Suggestion> found = new LinkedHashMap<String, Suggestion>();
        List<Resource> level = children(caller.getResource(base(field)));
        for (int depth = 0; depth < 2; depth++) {
            List<Resource> next = new ArrayList<Resource>();
            for (Resource folder : level) {
                if (projectsUsedBy(folder, Collections.singletonList(project)).contains(project)) {
                    offer(found, folder.getPath(), null, "Its pages use " + project, 1.5 - depth * 0.1);
                    continue;
                }
                double score = similarity(project, folder.getName());
                // another project's own folder is not suggested for the name alone
                if (score >= (CONTENT.equals(field) ? SIMILAR : 0.75) && !known.contains(folder.getName())) {
                    offer(found, folder.getPath(), null, "Similar name", score - depth * 0.05);
                }
                if (depth == 0) {
                    next.addAll(children(folder));
                }
            }
            level = next;
        }
        return best(found);
    }

    /** 0 to 1: how much two folder names look like the same one. */
    static double similarity(String one, String other) {
        String a = one.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        String b = other.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        if (a.equals(b)) {
            return 1;
        }
        int longest = Math.max(a.length(), b.length());
        double edits = 1.0 - (double) distance(a, b) / longest;
        int shortest = Math.min(a.length(), b.length());
        double contained = shortest >= 4 && (a.contains(b) || b.contains(a)) ? 0.6 + 0.35 * shortest / longest : 0;
        int prefix = 0;
        while (prefix < shortest && a.charAt(prefix) == b.charAt(prefix)) {
            prefix++;
        }
        double start = prefix >= 5 ? 0.4 + 0.4 * prefix / longest : 0;
        return Math.max(edits, Math.max(contained, start));
    }

    /** The number of single-letter changes between two names. */
    private static int distance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            row[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            int diagonal = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int above = row[j];
                row[j] = Math.min(Math.min(row[j] + 1, row[j - 1] + 1),
                        diagonal + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                diagonal = above;
            }
        }
        return row[b.length()];
    }

    private static String parent(String path) {
        return path.substring(0, path.lastIndexOf('/'));
    }

    private static String lastName(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }
}
