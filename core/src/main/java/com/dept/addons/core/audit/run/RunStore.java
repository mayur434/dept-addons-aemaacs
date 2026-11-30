package com.dept.addons.core.audit.run;

import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.AuditStage;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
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
        Resource root = resolver.getResource(ROOT);
        if (root == null) {
            throw new PersistenceException("The folder " + ROOT + " is missing");
        }
        String id = ID_TIME.format(now) + "-" + String.format("%08x", Integer.valueOf(RANDOM.nextInt()));
        Map<String, Object> values = request.toProperties();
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

    /** Marks a run to be stopped; its job sees the mark at the next check. Returns false if the run is already finished. */
    public static boolean requestStop(ResourceResolver resolver, String id, String user) throws PersistenceException {
        resolver.refresh();
        AuditRun run = find(resolver, id);
        if (run == null || run.getState().isFinished()) {
            return false;
        }
        run.stopRequestedBy(user);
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
    }
}
