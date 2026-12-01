package com.dept.addons.core.audit.reuse;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.analyse.ReuseFacts;
import com.dept.addons.core.audit.run.AddonVersion;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import com.dept.addons.core.audit.summary.Dates;
import com.dept.addons.core.common.validation.PathPolicy;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Which kept runs already answer a request, and the derived runs made from them (scope document, section 15.3).
 *
 * <p>A kept run <em>covers</em> a request only when a derived result would equal what a new run of the request would produce
 * from the same content. When that cannot be shown from what the run kept, it does not cover. The run must have succeeded,
 * not be marked for deletion, have read the repository itself (a derived run is never a source: what it can answer, its
 * source can), have been made by the running version of the add-on, and have read its content no longer ago than the
 * freshness limit. And:
 * <ul>
 * <li><b>Data:</b> it ran every reading stage the request's focus needs, with file fingerprints if the focus compares
 * files.</li>
 * <li><b>Projects:</b> a question about content needs exactly the same projects. A code health question may choose some of
 * them, unless a project left out holds a component named like one of AEM.</li>
 * <li><b>Filters:</b> a component or template filter of the run must be as wide as the request's; chosen templates must be
 * among those the run found. The page status is no condition: it only decides what is listed, and everything is kept.</li>
 * <li><b>Folders:</b> every folder of the request is one of the run's or below one.</li>
 * <li>Where the request leaves out content the run read (a folder, the Experience Fragments, or components through a
 * narrower component filter), every configuration the content named must belong to the projects; where it leaves out
 * content folders or components, so must every template found. A template filter needs neither.</li>
 * <li>A folder <em>below</em> one of the run's must be a page the run read, as must every folder between, at most four
 * levels down; and no template may hold a type defined under /libs that is not known to ship with AEM.</li>
 * <li>A run whose reading produced a warning answers only the same folders, stages and filters.</li>
 * </ul>
 */
public final class Reuse {

    private static final Logger LOG = LoggerFactory.getLogger(Reuse.class);

    private static final String GONE = "the earlier audit these results come from is not kept any more.";
    private static final String UNUSABLE = "the results of that earlier audit cannot be used again.";
    private static final String OTHER_VERSION = "that earlier audit was made by another version of Component Audit.";
    private static final String NOT_COVERED = "the earlier results do not cover this selection.";

    /** A kept run whose results answer a request. */
    public static final class Candidate {
        public final String runId;
        public final AuditFocus focus;
        public final String requestedBy;
        /** When that run read the repository. */
        public final Instant contentReadAt;

        public Candidate(String runId, AuditFocus focus, String requestedBy, Instant contentReadAt) {
            this.runId = runId;
            this.focus = focus;
            this.requestedBy = requestedBy;
            this.contentReadAt = contentReadAt;
        }
    }

    /** One look at a possible source: why it cannot be used, or what it offers. */
    private static final class Source {
        final String problem;
        final Candidate candidate;

        Source(String problem, Candidate candidate) {
            this.problem = problem;
            this.candidate = candidate;
        }
    }

    private Reuse() {
    }

    /** The kept runs that cover the request and are not older than {@code freshness}, newest content first. */
    public static List<Candidate> candidates(ResourceResolver service, AuditRequest request, Duration freshness, Instant now) {
        List<Candidate> found = new ArrayList<Candidate>();
        for (AuditRun run : RunStore.list(service)) {
            if (run.getDeleteRequestedBy() == null) {
                Source source = look(service, request, run);
                if (source.problem == null && !tooOld(source.candidate, freshness, now)) {
                    found.add(source.candidate);
                }
            }
        }
        // a stable sort: of runs with content of the same age, the newer run stays first
        Collections.sort(found, new Comparator<Candidate>() {
            @Override
            public int compare(Candidate a, Candidate b) {
                return b.contentReadAt.compareTo(a.contentReadAt);
            }
        });
        return found;
    }

    /**
     * Why the kept results of a run must not be used for a new derived run of the request, in words that can follow
     * "Not started: "; null when they may.
     */
    public static String coverageProblem(ResourceResolver service, AuditRequest request, String sourceRunId, Duration freshness,
            Instant now) {
        Source source = look(service, request, RunStore.find(service, sourceRunId));
        if (source.problem != null) {
            return source.problem;
        }
        return tooOld(source.candidate, freshness, now)
                ? "the content of that earlier audit was read more than " + freshness.toDays() + " days ago." : null;
    }

    /**
     * Like {@link #coverageProblem}, for a derived run that was already let in: its age was judged then, and a source someone
     * asked to delete meanwhile is still there for it.
     */
    static String sourceProblem(ResourceResolver service, AuditRequest request, String sourceRunId) {
        return look(service, request, RunStore.find(service, sourceRunId)).problem;
    }

    /** The id of a queued or running run that asks exactly the same question, or null. */
    public static String activeSameQuestion(ResourceResolver service, AuditRequest request) {
        List<AuditRun> same = RunStore.activeAsking(service, request);
        return same.isEmpty() ? null : same.get(0).getId();
    }

    /**
     * Stores a derived run of {@code sourceRunId}. The caller queues its prepare stage.
     *
     * @throws IllegalStateException with a message for people when that run no longer covers the request, or the same
     *                               question is already queued or running
     */
    public static AuditRun createDerived(ResourceResolver service, AuditRequest request, String sourceRunId, Duration freshness,
            Instant now) throws PersistenceException {
        service.refresh();
        if (activeSameQuestion(service, request) != null) {
            throw new IllegalStateException("The same audit is already queued or running.");
        }
        AuditRun source = RunStore.find(service, sourceRunId);
        String problem = source != null && source.getDeleteRequestedBy() != null ? GONE
                : coverageProblem(service, request, sourceRunId, freshness, now);
        if (problem != null) {
            throw new IllegalStateException(Character.toUpperCase(problem.charAt(0)) + problem.substring(1)
                    + " Start a new analysis.");
        }
        Instant readAt = look(service, request, source).candidate.contentReadAt;
        AuditRun derived = RunStore.createDerived(service, request, sourceRunId, readAt, now);
        RunStore.recordSources(service, derived.getId(), Collections.singletonList(sourceRunId));
        return RunStore.find(service, derived.getId());
    }

    /** The id of the run a derived run was made from, or null for a run that read the repository itself. */
    public static String basedOn(AuditRun run) {
        return run == null ? null : run.getBasedOnRunId();
    }

    private static boolean tooOld(Candidate candidate, Duration freshness, Instant now) {
        return candidate.contentReadAt.plus(freshness).isBefore(now);
    }

    private static Source look(ResourceResolver service, AuditRequest request, AuditRun run) {
        if (run == null) {
            return new Source(GONE, null);
        }
        if (run.getState() != RunState.SUCCEEDED || run.getBasedOnRunId() != null) {
            return new Source(UNUSABLE, null);
        }
        if (!AddonVersion.current().equals(run.getAddonVersion())) {
            return new Source(OTHER_VERSION, null);
        }
        try {
            AuditRequest source = run.getRequest(AuditLimits.DEFAULTS);
            ReuseFacts facts = RunFiles.read(service, run.getId(), ReuseFacts.FILE, ReuseFacts.class);
            Instant readAt = facts == null ? null : Dates.parse(facts.readAt);
            if (readAt == null) {
                return new Source(UNUSABLE, null);
            }
            if (!AddonVersion.current().equals(facts.addonVersion)) {
                return new Source(OTHER_VERSION, null);
            }
            if (!covers(source, facts, request)) {
                return new Source(NOT_COVERED, null);
            }
            return new Source(null, new Candidate(run.getId(), source.getFocus(), run.getRequestedBy(), readAt));
        } catch (IOException | RuntimeException e) {
            // a damaged earlier run is simply not offered
            LOG.warn("The results of audit run {} cannot be reused: its record cannot be read", run.getId(), e);
            return new Source(UNUSABLE, null);
        }
    }

    /** The rules of the class comment that compare the two questions. */
    private static boolean covers(AuditRequest source, ReuseFacts facts, AuditRequest wanted) {
        List<AuditStage> read = source.plan();
        List<AuditStage> needed = wanted.plan();
        // preparing, analysing and reporting are in every plan: what differs are the stages that read
        if (!read.containsAll(needed)
                || wanted.getFocus().fingerprintsComponents() && !source.getFocus().fingerprintsComponents()) {
            return false;
        }
        Set<String> projects = set(wanted.getProjects());
        if (!set(source.getProjects()).containsAll(projects)) {
            return false;
        }
        if (!wanted.getFocus().readsContent()) {
            // the component code was read whole, whatever the filters were
            Set<String> leftOut = set(source.getProjects());
            leftOut.removeAll(projects);
            return Collections.disjoint(leftOut, facts.platformLikeProjects);
        }
        if (!projects.equals(set(source.getProjects()))) {
            return false;
        }
        boolean sourceFiltered = filtersComponents(source);
        boolean sameComponents = set(source.getComponents()).equals(set(wanted.getComponents()))
                && set(source.getComponentGroups()).equals(set(wanted.getComponentGroups()));
        if (sourceFiltered && !(filtersComponents(wanted) && source.getComponents().containsAll(wanted.getComponents())
                && source.getComponentGroups().containsAll(wanted.getComponentGroups()))) {
            return false;
        }
        boolean templatesChosen = !wanted.getTemplates().isEmpty();
        if (!source.getTemplates().isEmpty() && !(templatesChosen && source.getTemplates().containsAll(wanted.getTemplates()))
                || !facts.templates.containsAll(wanted.getTemplates())) {
            return false;
        }
        if (!within(wanted.getContentRoots(), source.getContentRoots())
                || !within(wanted.getExperienceFragmentRoots(), source.getExperienceFragmentRoots())) {
            return false;
        }

        Set<String> sourceFolders = set(source.getContentRoots());
        sourceFolders.addAll(source.getExperienceFragmentRoots());
        Set<String> folders = set(wanted.getContentRoots());
        folders.addAll(wanted.getExperienceFragmentRoots());
        boolean sameFolders = folders.equals(sourceFolders);
        if (facts.readWarnings && !(sameFolders && sameComponents && reads(read, AuditStage.USAGE) == reads(needed, AuditStage.USAGE)
                && reads(read, AuditStage.FRAGMENTS) == reads(needed, AuditStage.FRAGMENTS)
                && set(source.getTemplates()).equals(set(wanted.getTemplates())))) {
            return false;
        }
        if (!templatesChosen) {
            if ((!sameFolders || !sameComponents) && !facts.ownConfigurations) {
                return false;
            }
            if ((!set(wanted.getContentRoots()).equals(set(source.getContentRoots())) || !sameComponents) && !facts.ownTemplates) {
                return false;
            }
        }
        folders.removeAll(sourceFolders);
        return folders.isEmpty() || facts.narrowerFolders.containsAll(folders) && !facts.platformTypesInTemplates;
    }

    private static boolean within(List<String> folders, List<String> wider) {
        for (String folder : folders) {
            boolean found = false;
            for (String other : wider) {
                found |= PathPolicy.isUnder(folder, other);
            }
            if (!found) {
                return false;
            }
        }
        return true;
    }

    private static boolean filtersComponents(AuditRequest request) {
        return !request.getComponents().isEmpty() || !request.getComponentGroups().isEmpty();
    }

    private static boolean reads(List<AuditStage> plan, AuditStage stage) {
        return plan.contains(stage);
    }

    private static Set<String> set(List<String> values) {
        return new HashSet<String>(values);
    }
}
