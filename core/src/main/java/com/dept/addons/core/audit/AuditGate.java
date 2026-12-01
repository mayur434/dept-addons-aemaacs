package com.dept.addons.core.audit;

import java.time.Duration;
import java.time.Instant;
import java.util.regex.Pattern;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ValueMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The single door a run has to pass before it reads anything: audits are not paused, no other run is active, and the run
 * limit allows it. These facts live on one node and change in one commit, so two Author pods cannot both pass: the repository rejects the second
 * commit. It fails closed: if the node is missing or the commit fails, the run does not start.
 */
public final class AuditGate {

    /** Created by repoinit; only the audit service user may write it. */
    public static final String PATH = "/var/dept-addons/audit/gate";

    static final String LOCK_RUN = "lockRunId";
    static final String LOCK_SINCE = "lockSince";
    static final String RUNS = "runs";
    /** Set while the lock is held by a run that reads nothing and so was not counted. */
    static final String LOCK_UNCOUNTED = "lockUncounted";
    /** The run that took the one place for a scheduled run. It counts only while that run still waits for its time. */
    static final String SCHEDULED_RUN = "scheduledRunId";

    private static final Logger LOG = LoggerFactory.getLogger(AuditGate.class);
    private static final Pattern RUN_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private AuditGate() {
    }

    public enum Outcome {
        ENTERED, PAUSED, BUSY, LIMIT_REACHED, UNAVAILABLE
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
        return pass(resolver, runId, cap, staleAfter, now);
    }

    /**
     * The door for a derived run, which reads nothing from the content: audits must not be paused and no other run may be
     * active, but the run limit is neither asked nor charged. The lock remembers this, and no stage that reads may run under it.
     */
    public static Result enterWithoutCounting(ResourceResolver resolver, String runId, Duration staleAfter, Instant now) {
        return pass(resolver, runId, null, staleAfter, now);
    }

    /** @param cap the run limit to count the run against, or null for a run that is not counted */
    private static Result pass(ResourceResolver resolver, String runId, RunCap cap, Duration staleAfter, Instant now) {
        if (runId == null || !RUN_ID.matcher(runId).matches()) {
            throw new IllegalArgumentException("Not a run id: " + runId);
        }
        resolver.refresh();
        ModifiableValueMap gate = gate(resolver);
        if (gate == null) {
            return new Result(Outcome.UNAVAILABLE, null, null);
        }
        if (gate.containsKey(AuditPause.PAUSED_SINCE)) {
            return new Result(Outcome.PAUSED, null, null);
        }
        String holder = liveHolder(gate, staleAfter, now);
        if (holder != null && !holder.equals(runId)) {
            return new Result(Outcome.BUSY, holder, null);
        }
        if (cap == null) {
            gate.put(LOCK_UNCOUNTED, Boolean.TRUE);
        } else {
            QuotaLedger.Decision decision = QuotaLedger.enter(gate.get(RUNS, String[].class), cap, now, runId);
            if (!decision.allowed) {
                return new Result(Outcome.LIMIT_REACHED, null, decision.nextAllowedAt);
            }
            gate.put(RUNS, decision.entries.toArray(new String[0]));
            gate.remove(LOCK_UNCOUNTED);
        }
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

    /** What the gate would say now, without changing anything. */
    public static final class State {
        public final boolean available;
        /** The run that holds a lock that has not expired, or null. */
        public final String activeRunId;
        public final int runsLeft;
        /** When the next run may start; null while runs are left. */
        public final Instant nextAllowedAt;

        private State(boolean available, String activeRunId, int runsLeft, Instant nextAllowedAt) {
            this.available = available;
            this.activeRunId = activeRunId;
            this.runsLeft = runsLeft;
            this.nextAllowedAt = nextAllowedAt;
        }
    }

    /** For a quick answer to a person; the decision that counts is made by {@link #enter}. */
    public static State state(ResourceResolver resolver, RunCap cap, Duration staleAfter, Instant now) {
        resolver.refresh();
        Resource resource = resolver.getResource(PATH);
        if (resource == null) {
            return new State(false, null, 0, null);
        }
        ValueMap gate = resource.getValueMap();
        QuotaLedger.Decision decision = QuotaLedger.peek(gate.get(RUNS, String[].class), cap, now);
        return new State(true, liveHolder(gate, staleAfter, now), decision.runsLeft, decision.nextAllowedAt);
    }

    /** True while the run holds the lock; a stage after prepare does nothing without it. */
    public static boolean holds(ResourceResolver resolver, String runId) {
        Resource resource = resolver.getResource(PATH);
        return resource != null && runId != null && runId.equals(resource.getValueMap().get(LOCK_RUN, String.class));
    }

    /** True when the lock is held by a run that was let in without being counted. */
    public static boolean heldWithoutCounting(ResourceResolver resolver) {
        Resource resource = resolver.getResource(PATH);
        return resource != null && resource.getValueMap().get(LOCK_RUN, String.class) != null
                && resource.getValueMap().get(LOCK_UNCOUNTED, false);
    }

    /** The run named by the lock, expired or not; null when there is no lock. */
    public static String holder(ResourceResolver resolver) {
        Resource resource = resolver.getResource(PATH);
        return resource == null ? null : resource.getValueMap().get(LOCK_RUN, String.class);
    }

    private static String liveHolder(ValueMap gate, Duration staleAfter, Instant now) {
        String holder = gate.get(LOCK_RUN, String.class);
        Long since = gate.get(LOCK_SINCE, Long.class);
        boolean live = holder != null && since != null && Instant.ofEpochMilli(since.longValue()).plus(staleAfter).isAfter(now);
        return live ? holder : null;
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
        gate.remove(LOCK_UNCOUNTED);
        try {
            resolver.commit();
            return true;
        } catch (PersistenceException e) {
            LOG.warn("Run {} could not free the audit lock; it expires by itself", runId, e);
            resolver.revert();
            return false;
        }
    }

    /**
     * Takes the one place for a scheduled run, without committing: the caller saves it together with the run, and of two that
     * do so at once the repository rejects the second. Call it only after finding, on the same view of the repository, that no
     * run waits for its time; whatever the gate still names is then left over and is replaced. False if the gate is missing.
     */
    public static boolean claimScheduled(ResourceResolver resolver, String runId) {
        ModifiableValueMap gate = gate(resolver);
        if (gate == null) {
            return false;
        }
        gate.put(SCHEDULED_RUN, runId);
        return true;
    }

    /** Gives the place for a scheduled run back if this run took it; the caller commits. */
    public static void releaseScheduled(ResourceResolver resolver, String runId) {
        Resource resource = resolver.getResource(PATH);
        if (resource != null && runId.equals(resource.getValueMap().get(SCHEDULED_RUN, String.class))) {
            ModifiableValueMap gate = gate(resolver);
            if (gate != null) {
                gate.remove(SCHEDULED_RUN);
            }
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
