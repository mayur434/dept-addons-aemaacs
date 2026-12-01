package com.dept.addons.core.audit.run;

import com.dept.addons.core.audit.AuditGate;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.result.ReadVolume;
import com.dept.addons.core.audit.AuditStage;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;

/** The run records under {@code /var/dept-addons/audit/runs}. Only the audit service user writes them. */
public final class RunStore {

    /** Created by repoinit. */
    public static final String ROOT = "/var/dept-addons/audit/runs";

    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final DateTimeFormatter ID_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);
    private static final SecureRandom RANDOM = new SecureRandom();

    private RunStore() {
    }

    /** Stores a new queued run and commits it. */
    public static AuditRun create(ResourceResolver resolver, AuditRequest request, Instant now) throws PersistenceException {
        return create(resolver, request, now, null);
    }

    /** Stores a new run and commits it: scheduled for {@code scheduledFor}, or queued at once when that is null. */
    public static AuditRun create(ResourceResolver resolver, AuditRequest request, Instant now, Instant scheduledFor)
            throws PersistenceException {
        return store(resolver, request, now, scheduledFor, Collections.<String, Object>emptyMap(), false);
    }

    /**
     * Stores a new queued run made by a repeating audit and commits it. It passes the same checks as every run when its first
     * stage starts.
     */
    public static AuditRun createRepeating(ResourceResolver resolver, AuditRequest request, String name, Instant now)
            throws PersistenceException {
        return store(resolver, request, now, null, Collections.<String, Object>singletonMap(AuditRun.REPEATING, name), false);
    }

    /**
     * Stores the one run that may wait for its time, taking its place on the {@link AuditGate} in the same commit. Returns null,
     * and stores nothing, when another run has that place, also when it took it at the same moment.
     */
    public static AuditRun createScheduled(ResourceResolver resolver, AuditRequest request, Instant now, Instant scheduledFor)
            throws PersistenceException {
        resolver.refresh();
        if (findScheduled(resolver) != null) {
            return null;
        }
        try {
            return store(resolver, request, now, scheduledFor, Collections.<String, Object>emptyMap(), true);
        } catch (PersistenceException e) {
            resolver.revert();
            resolver.refresh();
            if (findScheduled(resolver) != null) {
                return null;
            }
            throw e;
        }
    }

    /**
     * Stores a new queued run that is made from the results of a kept run, and commits it. Whether that run covers the request
     * is checked by the caller and, authoritatively, by the prepare stage.
     *
     * @param readAt when the results were read from the repository
     */
    public static AuditRun createDerived(ResourceResolver resolver, AuditRequest request, String sourceRunId, Instant readAt,
            Instant now) throws PersistenceException {
        Map<String, Object> source = new HashMap<String, Object>();
        source.put(AuditRun.BASED_ON, sourceRunId);
        source.put(AuditRun.BASED_ON_READ_AT, Long.valueOf(readAt.toEpochMilli()));
        return store(resolver, request, now, null, source, false);
    }

    private static AuditRun store(ResourceResolver resolver, AuditRequest request, Instant now, Instant scheduledFor,
            Map<String, Object> more, boolean claimSchedule) throws PersistenceException {
        Resource root = resolver.getResource(ROOT);
        if (root == null) {
            throw new PersistenceException("The folder " + ROOT + " is missing");
        }
        String id = ID_TIME.format(now) + "-" + String.format("%08x", Integer.valueOf(RANDOM.nextInt()));
        Map<String, Object> values = request.toProperties();
        values.putAll(more);
        values.put("jcr:primaryType", "nt:unstructured");
        if (scheduledFor == null) {
            values.put(AuditRun.STATE, RunState.QUEUED.name());
        } else {
            values.put(AuditRun.STATE, RunState.SCHEDULED.name());
            values.put(AuditRun.SCHEDULED_FOR, Long.valueOf(scheduledFor.toEpochMilli()));
        }
        values.put(AuditRun.STAGE, AuditStage.PREPARE.getId());
        values.put(AuditRun.CREATED, Long.valueOf(now.toEpochMilli()));
        values.put(AuditRun.UPDATED, Long.valueOf(now.toEpochMilli()));
        Resource created = resolver.create(root, id, values);
        if (claimSchedule && !AuditGate.claimScheduled(resolver, id)) {
            resolver.revert();
            throw new PersistenceException("The audit gate is missing or cannot be written");
        }
        resolver.commit();
        return new AuditRun(created);
    }

    /** The run, or null when there is none with this id. */
    public static AuditRun find(ResourceResolver resolver, String id) {
        if (id == null || !ID.matcher(id).matches()) {
            return null;
        }
        Resource resource = resolver.getResource(ROOT + "/" + id);
        return resource == null ? null : new AuditRun(resource);
    }

    /** Every stored run, newest first. Retention keeps this list short. */
    public static List<AuditRun> list(ResourceResolver resolver) {
        List<AuditRun> runs = new ArrayList<AuditRun>();
        Resource root = resolver.getResource(ROOT);
        if (root != null) {
            for (Resource child : root.getChildren()) {
                if (child.getValueMap().containsKey(AuditRun.STATE)) {
                    runs.add(new AuditRun(child));
                }
            }
        }
        Collections.sort(runs, new Comparator<AuditRun>() {
            @Override
            public int compare(AuditRun a, AuditRun b) {
                // the id starts with the creation time, so it settles runs created in the same millisecond
                int byTime = Long.compare(millis(b.getCreatedAt()), millis(a.getCreatedAt()));
                return byTime != 0 ? byTime : b.getId().compareTo(a.getId());
            }
        });
        return runs;
    }

    /**
     * The queued and running runs that ask the same question, oldest first. A run that was asked to stop is not among them,
     * and neither is a scheduled run, which has not been queued yet.
     */
    public static List<AuditRun> activeAsking(ResourceResolver resolver, AuditRequest request) {
        List<AuditRun> same = new ArrayList<AuditRun>();
        for (AuditRun run : list(resolver)) {
            boolean active = run.getState() == RunState.QUEUED || run.getState() == RunState.RUNNING;
            if (active && run.getStopRequestedBy() == null && asks(run, request)) {
                same.add(0, run);
            }
        }
        return same;
    }

    private static boolean asks(AuditRun run, AuditRequest request) {
        try {
            return request.sameQuestion(run.getRequest(AuditLimits.DEFAULTS));
        } catch (IllegalArgumentException e) {
            // a record that does not describe a valid request asks nothing
            return false;
        }
    }

    private static long millis(Instant instant) {
        return instant == null ? 0L : instant.toEpochMilli();
    }

    /** Puts the headline counts of the result on the run record and commits. */
    public static void recordCounts(ResourceResolver resolver, String id, Map<String, Integer> counts) throws PersistenceException {
        resolver.refresh();
        AuditRun run = find(resolver, id);
        if (run != null && !run.getState().isFinished()) {
            run.counts(counts);
            resolver.commit();
        }
    }

    /** Records how much a run read, so that showing it never opens the stored result, and commits. */
    public static void recordVolume(ResourceResolver resolver, String id, ReadVolume volume) throws PersistenceException {
        resolver.refresh();
        AuditRun run = find(resolver, id);
        if (run != null && !run.getState().isFinished()) {
            run.volume(volume);
            resolver.commit();
        }
    }

    /** Records where the email of a run stands, and commits. */
    public static void recordEmail(ResourceResolver resolver, String id, EmailState state, String message, int recipients, Instant now)
            throws PersistenceException {
        resolver.refresh();
        AuditRun run = find(resolver, id);
        if (run != null) {
            run.email(state, message, recipients, now);
            resolver.commit();
        }
    }

    /**
     * Notes that a finished run is to be emailed, and commits. False when the run's email already has a state, so only one
     * caller starts it; two at the same moment collide in the repository, and one of them gets the exception.
     */
    public static boolean requestEmail(ResourceResolver resolver, String id, Instant now) throws PersistenceException {
        resolver.refresh();
        AuditRun run = find(resolver, id);
        if (run == null || run.getEmailState() != null) {
            return false;
        }
        run.email(EmailState.REQUESTED, "Waiting for the email workflow.", 0, now);
        resolver.commit();
        return true;
    }

    /**
     * Takes a requested email for sending and commits. False when there is nothing to take, so an email is sent at most
     * once. Two takers at the same moment collide in the repository, and one of them gets the exception.
     */
    public static boolean claimEmail(ResourceResolver resolver, String id, Instant now) throws PersistenceException {
        resolver.refresh();
        AuditRun run = find(resolver, id);
        if (run == null || run.getEmailState() != EmailState.REQUESTED) {
            return false;
        }
        run.email(EmailState.SENDING, "The email is being sent.", 0, now);
        resolver.commit();
        return true;
    }

    /** Records the kept runs a new run is built from, so that the clean-up leaves them while it waits or runs; commits. */
    public static void recordSources(ResourceResolver resolver, String id, List<String> sourceRunIds) throws PersistenceException {
        resolver.refresh();
        AuditRun run = find(resolver, id);
        if (run != null && !run.getState().isFinished()) {
            run.sourceRunIds(sourceRunIds);
            resolver.commit();
        }
    }

    /** Marks a run to be stopped; its job sees the mark at the next check. Returns false if the run is already finished. */
    public static boolean requestStop(ResourceResolver resolver, String id, String user) throws PersistenceException {
        resolver.refresh();
        AuditRun run = find(resolver, id);
        if (run == null || run.getState().isFinished()) {
            return false;
        }
        run.stopRequestedBy(user);
        // a cancelled run no longer holds the place for a scheduled run
        AuditGate.releaseScheduled(resolver, id);
        resolver.commit();
        return true;
    }

    /** The run that is waiting for its time and has not been cancelled, or null. */
    public static AuditRun findScheduled(ResourceResolver resolver) {
        for (AuditRun run : list(resolver)) {
            if (run.getState() == RunState.SCHEDULED && run.getStopRequestedBy() == null) {
                return run;
            }
        }
        return null;
    }

    /** Marks a finished run to be removed by the clean-up job. Returns false if the run is unknown or not finished. */
    public static boolean requestDelete(ResourceResolver resolver, String id, String user) throws PersistenceException {
        resolver.refresh();
        AuditRun run = find(resolver, id);
        if (run == null || !run.getState().isFinished()) {
            return false;
        }
        run.deleteRequestedBy(user);
        resolver.commit();
        return true;
    }

    /** Removes the record; the caller commits. */
    static void delete(ResourceResolver resolver, AuditRun run) throws PersistenceException {
        Resource resource = resolver.getResource(ROOT + "/" + run.getId());
        if (resource != null) {
            resolver.delete(resource);
        }
        AuditGate.releaseScheduled(resolver, run.getId());
    }
}
