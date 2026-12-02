package com.dept.addons.core.audit.content;

import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import com.dept.addons.core.audit.run.AddonVersion;
import com.dept.addons.core.audit.run.AuditRun;
import com.dept.addons.core.audit.run.RunFiles;
import com.dept.addons.core.audit.run.RunState;
import com.dept.addons.core.audit.run.RunStore;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * What a successful run keeps of what it read ({@code read-base/} below its record), so that a later run of the same question
 * reads only the pages that changed and takes the rest from it. The pages and the nodes found are kept as they were saved,
 * and, of the checkpoint, the resource types each folder held, which tell later whether the content changed behind the pages'
 * backs. Which later runs may read from it: same question, same version of the add-on, and a last full read that is not too
 * old ({@link #find}). Only a run that looks at every component, every template and every page of its folders can be read
 * from: with a filter the pages it read depend on what it found.
 */
public final class ReadBase {

    static final String PAGES = "read-base/pages.ndjson.gz";
    static final String HITS = "read-base/usage.ndjson.gz";
    static final String STATE = "read-base/content-state.json.gz";
    /** Written last: its presence says that the data is complete. */
    static final String FACTS = "read-base/facts.json.gz";

    private ReadBase() {
    }

    /** What a run read, as far as a later run needs to know it before reading the data itself. */
    public static final class Facts {
        public String addonVersion = "";
        /** When the content was read from the repository, ISO-8601. */
        public String readAt = "";
        /** When the data last was read in full: that of the run it was taken from, if it was not read in full itself. */
        public String fullReadAt = "";
    }

    /** An earlier run that a new run may read from. */
    public static final class Base {
        public final String runId;
        public final Facts facts;
        final ContentData.State state;

        Base(String runId, Facts facts, ContentData.State state) {
            this.runId = runId;
            this.facts = facts;
            this.state = state;
        }
    }

    /** Whether runs of this request can read from an earlier run, or be read from. */
    public static boolean eligible(AuditRequest request) {
        List<AuditStage> plan = request.plan();
        return (plan.contains(AuditStage.USAGE) || plan.contains(AuditStage.FRAGMENTS)) && request.getComponents().isEmpty()
                && request.getComponentGroups().isEmpty() && request.getTemplates().isEmpty() && request.getSampleFolders().isEmpty();
    }

    /**
     * The newest earlier run that a run of {@code request} may read from, or null: it succeeded, was made by this version of the
     * add-on, asked the same question, has kept its data, and last read it in full less than {@code fullReadEveryDays} ago.
     */
    public static Base find(ResourceResolver resolver, String runId, AuditRequest request, int fullReadEveryDays, Instant now)
            throws IOException {
        if (fullReadEveryDays <= 0 || !eligible(request)) {
            return null;
        }
        for (AuditRun run : RunStore.list(resolver)) {
            if (run.getId().equals(runId) || run.getState() != RunState.SUCCEEDED || run.getDeleteRequestedBy() != null
                    || !AddonVersion.current().equals(run.getAddonVersion()) || !asks(run, request)) {
                continue;
            }
            Facts facts = RunFiles.read(resolver, run.getId(), FACTS, Facts.class);
            if (facts == null || !AddonVersion.current().equals(facts.addonVersion)) {
                continue;
            }
            Instant full = instant(facts.fullReadAt);
            if (full == null || full.plus(Duration.ofDays(fullReadEveryDays)).isBefore(now)) {
                continue;
            }
            ContentData.State state = RunFiles.read(resolver, run.getId(), STATE, ContentData.State.class);
            if (state != null) {
                return new Base(run.getId(), facts, state);
            }
        }
        return null;
    }

    /** The base of the run with this id, or null when it is gone or incomplete. */
    static Base of(ResourceResolver resolver, String baseId) throws IOException {
        if (baseId == null || baseId.isEmpty() || RunStore.find(resolver, baseId) == null) {
            return null;
        }
        Facts facts = RunFiles.read(resolver, baseId, FACTS, Facts.class);
        ContentData.State state = RunFiles.read(resolver, baseId, STATE, ContentData.State.class);
        return facts == null || state == null ? null : new Base(baseId, facts, state);
    }

    private static boolean asks(AuditRun run, AuditRequest request) {
        try {
            return request.sameQuestion(run.getRequest(AuditLimits.DEFAULTS));
        } catch (IllegalArgumentException e) {
            // a record that does not describe a valid request asks nothing
            return false;
        }
    }

    static Instant instant(String text) {
        try {
            return text == null || text.isEmpty() ? null : Instant.parse(text);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /**
     * Keeps what the run read, last its facts; commits. Nothing is kept for a run that cannot be read from, or that was made by
     * another version than the one that started it.
     */
    public static void keep(ResourceResolver resolver, String runId, AuditRequest request, ContentData.State state,
            List<ContentData.Page> pages, Iterable<ContentData.Hit> hits) throws IOException {
        AuditRun run = RunStore.find(resolver, runId);
        if (state == null || !eligible(request) || run == null || !AddonVersion.current().equals(run.getAddonVersion())) {
            return;
        }
        ContentData.State kept = new ContentData.State();
        kept.contentReadAt = state.contentReadAt;
        kept.types = state.types;
        RunFiles.writeLines(resolver, runId, PAGES, pages);
        RunFiles.writeLines(resolver, runId, HITS, hits);
        RunFiles.write(resolver, runId, STATE, kept);
        Facts facts = new Facts();
        facts.addonVersion = AddonVersion.current();
        facts.readAt = state.contentReadAt;
        facts.fullReadAt = state.baseRun.isEmpty() ? state.contentReadAt : state.fullReadAt;
        RunFiles.write(resolver, runId, FACTS, facts);
    }
}
