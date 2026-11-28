package com.dept.addons.core.audit;

import java.time.Duration;
import java.time.Instant;
import java.util.regex.Pattern;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The single door a run has to pass before it reads anything: no other run is active, and the run limit allows it. Both
 * facts live on one node and change in one commit, so two Author pods cannot both pass: the repository rejects the second
 * commit. It fails closed: if the node is missing or the commit fails, the run does not start.
 */
public final class AuditGate {

    /** Created by repoinit; only the audit service user may write it. */
    public static final String PATH = "/var/dept-addons/audit/gate";

    static final String LOCK_RUN = "lockRunId";
    static final String LOCK_SINCE = "lockSince";
    static final String RUNS = "runs";

    private static final Logger LOG = LoggerFactory.getLogger(AuditGate.class);
    private static final Pattern RUN_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private AuditGate() {
    }

    public enum Outcome {
        ENTERED, BUSY, LIMIT_REACHED, UNAVAILABLE
    }

    public static final class Result {
        public final Outcome outcome;
        /** With {@link Outcome#BUSY}: the run that holds the lock. */
        public final String activeRunId;
        /** With {@link Outcome#LIMIT_REACHED}: when the next run may start. */
        public final Instant nextAllowedAt;

        private Result(Outcome outcome, String activeRunId, Instant nextAllowedAt) {
            this.outcome = outcome;
            this.activeRunId = activeRunId;
            this.nextAllowedAt = nextAllowedAt;
        }
    }

    /**
     * @param resolver   the audit service resolver, with no unsaved changes
     * @param staleAfter how old a lock must be before it is treated as left behind by a run that died; longer than the
     *                   longest run allowed
     */
    public static Result enter(ResourceResolver resolver, String runId, RunCap cap, Duration staleAfter, Instant now) {
        if (runId == null || !RUN_ID.matcher(runId).matches()) {
            throw new IllegalArgumentException("Not a run id: " + runId);
        }
        resolver.refresh();
        ModifiableValueMap gate = gate(resolver);
        if (gate == null) {
            return new Result(Outcome.UNAVAILABLE, null, null);
        }
        String holder = gate.get(LOCK_RUN, String.class);
        Long since = gate.get(LOCK_SINCE, Long.class);
        if (holder != null && !holder.equals(runId) && since != null
                && Instant.ofEpochMilli(since.longValue()).plus(staleAfter).isAfter(now)) {
            return new Result(Outcome.BUSY, holder, null);
        }
        QuotaLedger.Decision decision = QuotaLedger.enter(gate.get(RUNS, String[].class), cap, now, runId);
        if (!decision.allowed) {
            return new Result(Outcome.LIMIT_REACHED, null, decision.nextAllowedAt);
        }
        gate.put(RUNS, decision.entries.toArray(new String[0]));
        gate.put(LOCK_RUN, runId);
        gate.put(LOCK_SINCE, Long.valueOf(now.toEpochMilli()));
        try {
            resolver.commit();
        } catch (PersistenceException e) {
            LOG.warn("Run {} did not pass the audit gate: the change could not be saved", runId, e);
            resolver.revert();
            return new Result(Outcome.UNAVAILABLE, null, null);
        }
        return new Result(Outcome.ENTERED, null, null);
    }

    /** Frees the lock if this run holds it; the run stays counted. Returns false if the change could not be saved. */
    public static boolean release(ResourceResolver resolver, String runId) {
        resolver.refresh();
        ModifiableValueMap gate = gate(resolver);
        if (gate == null || runId == null || !runId.equals(gate.get(LOCK_RUN, String.class))) {
            return true;
        }
        gate.remove(LOCK_RUN);
        gate.remove(LOCK_SINCE);
        try {
            resolver.commit();
            return true;
        } catch (PersistenceException e) {
            LOG.warn("Run {} could not free the audit lock; it expires by itself", runId, e);
            resolver.revert();
            return false;
        }
    }

    private static ModifiableValueMap gate(ResourceResolver resolver) {
        Resource resource = resolver.getResource(PATH);
        ModifiableValueMap values = resource == null ? null : resource.adaptTo(ModifiableValueMap.class);
        if (values == null) {
            LOG.error("The audit gate {} is missing or cannot be written; no audit can start", PATH);
        }
        return values;
    }
}
