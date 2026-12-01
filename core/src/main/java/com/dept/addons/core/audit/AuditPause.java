package com.dept.addons.core.audit;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ValueMap;

/**
 * Stops all audits after repeated failures, until an audit administrator resumes them. A failure is a run that started and
 * could not finish; a run that was refused or stopped is not one, and a successful run starts the count again. The facts are
 * kept on the gate node, so the gate can refuse a run in the same save in which it would let one in.
 */
public final class AuditPause {

    public static final int FAILURES_TO_PAUSE = 2;
    private static final int FAILURES_KEPT = 5;
    private static final int MESSAGE_LIMIT = 500;

    static final String FAILURES = "failures";
    static final String PAUSED_SINCE = "pausedSince";
    static final String ALERT = "pauseAlert";
    /** Marks that someone is sending the alert; after a while the sender counts as lost. */
    private static final String SENDING = "sending@";
    private static final long SENDING_LIMIT_MILLIS = 600000L;

    private AuditPause() {
    }

    public static final class Failure {
        public final String runId;
        public final Instant at;
        public final String message;

        private Failure(String runId, Instant at, String message) {
            this.runId = runId;
            this.at = at;
            this.message = message;
        }
    }

    public static final class State {
        public final boolean paused;
        public final Instant since;
        /** The latest failures, oldest first. */
        public final List<Failure> failures;
        /** What was sent to tell the administrators; null while nothing has been sent. */
        public final String alert;

        private State(Instant since, List<Failure> failures, String alert) {
            this.paused = since != null;
            this.since = since;
            this.failures = Collections.unmodifiableList(failures);
            this.alert = alert;
        }
    }

    public static State read(ResourceResolver resolver) {
        Resource gate = resolver.getResource(AuditGate.PATH);
        if (gate == null) {
            return new State(null, new ArrayList<Failure>(), null);
        }
        ValueMap values = gate.getValueMap();
        Long since = values.get(PAUSED_SINCE, Long.class);
        List<Failure> failures = new ArrayList<Failure>();
        for (String text : values.get(FAILURES, new String[0])) {
            String[] parts = text.split("@", 3);
            if (parts.length == 3) {
                try {
                    failures.add(new Failure(parts[0], Instant.ofEpochMilli(Long.parseLong(parts[1])), parts[2]));
                } catch (NumberFormatException e) {
                    // not written by this add-on
                    continue;
                }
            }
        }
        String alert = values.get(ALERT, String.class);
        return new State(since == null ? null : Instant.ofEpochMilli(since.longValue()), failures,
                alert == null || alert.startsWith(SENDING) ? null : alert);
    }

    /** Counts a failed run, and pauses when there are too many in a row. The caller commits. */
    public static void noteFailure(ResourceResolver resolver, String runId, String message, Instant now) {
        ModifiableValueMap gate = gate(resolver);
        if (gate == null) {
            return;
        }
        List<String> failures = new ArrayList<String>();
        Collections.addAll(failures, gate.get(FAILURES, new String[0]));
        String text = message == null ? "" : message;
        failures.add(runId + "@" + now.toEpochMilli() + "@" + (text.length() > MESSAGE_LIMIT ? text.substring(0, MESSAGE_LIMIT) : text));
        while (failures.size() > FAILURES_KEPT) {
            failures.remove(0);
        }
        gate.put(FAILURES, failures.toArray(new String[0]));
        if (failures.size() >= FAILURES_TO_PAUSE && !gate.containsKey(PAUSED_SINCE)) {
            gate.put(PAUSED_SINCE, Long.valueOf(now.toEpochMilli()));
        }
    }

    /** A run succeeded, so earlier failures no longer count. A pause stays until it is resumed. The caller commits. */
    public static void noteSuccess(ResourceResolver resolver) {
        ModifiableValueMap gate = gate(resolver);
        if (gate != null && !gate.containsKey(PAUSED_SINCE)) {
            gate.remove(FAILURES);
        }
    }

    /**
     * Takes the sending of the alert, so that two callers never tell the administrators twice. False if it was sent, is being
     * sent, or another caller took it in the same moment. Commits.
     */
    public static boolean claimAlert(ResourceResolver resolver, Instant now) {
        resolver.refresh();
        ModifiableValueMap gate = gate(resolver);
        if (gate == null || !gate.containsKey(PAUSED_SINCE)) {
            return false;
        }
        String alert = gate.get(ALERT, String.class);
        if (alert != null && (!alert.startsWith(SENDING) || now.toEpochMilli() - since(alert) < SENDING_LIMIT_MILLIS)) {
            return false;
        }
        gate.put(ALERT, SENDING + now.toEpochMilli());
        try {
            resolver.commit();
            return true;
        } catch (PersistenceException e) {
            resolver.revert();
            return false;
        }
    }

    private static long since(String sending) {
        try {
            return Long.parseLong(sending.substring(SENDING.length()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Gives the claim back after a failed send, so that a later call tries again. Commits. */
    public static void releaseAlert(ResourceResolver resolver) throws PersistenceException {
        resolver.refresh();
        ModifiableValueMap gate = gate(resolver);
        if (gate != null && gate.get(ALERT, "").startsWith(SENDING)) {
            gate.remove(ALERT);
            resolver.commit();
        }
    }

    public static void alertRaised(ResourceResolver resolver, String reference) throws PersistenceException {
        resolver.refresh();
        ModifiableValueMap gate = gate(resolver);
        if (gate != null && gate.containsKey(PAUSED_SINCE)) {
            gate.put(ALERT, reference);
            resolver.commit();
        }
    }

    /** Lets audits run again. False if they were not paused. */
    public static boolean resume(ResourceResolver resolver) throws PersistenceException {
        resolver.refresh();
        ModifiableValueMap gate = gate(resolver);
        if (gate == null || !gate.containsKey(PAUSED_SINCE)) {
            return false;
        }
        gate.remove(PAUSED_SINCE);
        gate.remove(FAILURES);
        gate.remove(ALERT);
        resolver.commit();
        return true;
    }

    private static ModifiableValueMap gate(ResourceResolver resolver) {
        Resource gate = resolver.getResource(AuditGate.PATH);
        return gate == null ? null : gate.adaptTo(ModifiableValueMap.class);
    }
}
