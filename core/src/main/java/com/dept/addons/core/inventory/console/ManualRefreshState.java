package com.dept.addons.core.inventory.console;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceUtil;

/**
 * What the add-on remembers about manual refreshes, in its own area ({@code /conf/dept-addons/component-inventory/state}):
 * <ul>
 *   <li>when and by whom the last manual refresh was accepted (the start of the limit window);</li>
 *   <li>a refresh that is waiting for the window to open ("Refresh when available"): who asked, when, and when it is due;</li>
 *   <li>what happened to the last waiting refresh: it ran, it was not needed, it was cancelled or it could not start.</li>
 * </ul>
 * The time of an accepted refresh is written before the run is queued, in the same step that checks the limit, so two presses within
 * the same second cannot both pass, and it is read again after a restart or on another Author instance, which the job history alone
 * would not guarantee. The person who presses the button already needs write access to the area, so the caller's own resolver is
 * used; the executor that starts a waiting refresh runs as the service user, which may write this one node and nothing else there.
 */
final class ManualRefreshState {

    static final String PATH = SettingsStore.ROOT + "/state";
    private static final String AT = "lastManualRefreshAt";
    private static final String BY = "lastManualRefreshBy";
    private static final String D_ID = "deferredId";
    private static final String D_BY = "deferredBy";
    private static final String D_REQUESTED = "deferredRequestedAt";
    private static final String D_RUN_AT = "deferredRunAt";
    private static final String O_KIND = "outcomeKind";
    private static final String O_AT = "outcomeAt";
    private static final String O_REFRESH_AT = "outcomeRefreshAt";
    private static final String O_REFRESH_TRIGGER = "outcomeRefreshTrigger";
    private static final String O_REASON = "outcomeReason";

    /** When and by whom the last manual refresh was accepted. */
    static final class Marker {
        final Instant at;
        final String by;

        Marker(Instant at, String by) {
            this.at = at;
            this.by = by;
        }
    }

    /** A refresh that waits for the window to open. {@code id} ties the request to the scheduled job that will start it. */
    static final class Pending {
        final String id;
        final String by;
        final Instant requestedAt;
        final Instant runAt;

        Pending(String id, String by, Instant requestedAt, Instant runAt) {
            this.id = id;
            this.by = by;
            this.requestedAt = requestedAt;
            this.runAt = runAt;
        }
    }

    /** What happened to the last waiting refresh. {@code kind} is ran, skipped, cancelled or failed. */
    static final class Outcome {
        final String kind;
        final Instant at;
        /** For "skipped": the refresh that already covered the request, and how it was started. */
        final Instant refreshAt;
        final String refreshTrigger;
        /** For "failed": why. */
        final String reason;

        Outcome(String kind, Instant at, Instant refreshAt, String refreshTrigger, String reason) {
            this.kind = kind;
            this.at = at;
            this.refreshAt = refreshAt;
            this.refreshTrigger = refreshTrigger;
            this.reason = reason;
        }

        static Outcome of(String kind, Instant at) {
            return new Outcome(kind, at, null, null, null);
        }
    }

    /** Everything in the record, read together. */
    static final class Snapshot {
        final Marker marker;
        final Pending pending;
        final Outcome outcome;

        Snapshot(Marker marker, Pending pending, Outcome outcome) {
            this.marker = marker;
            this.pending = pending;
            this.outcome = outcome;
        }
    }

    private ManualRefreshState() {
    }

    // ------------------------------------------------------------------------------------------------------------------ read

    static Snapshot snapshot(ResourceResolver resolver) {
        Resource node = resolver.getResource(PATH);
        return new Snapshot(marker(node), pending(node), outcome(node));
    }

    /** The last accepted manual refresh, or null when there is none or the record cannot be read. */
    static Marker read(ResourceResolver resolver) {
        return marker(resolver.getResource(PATH));
    }

    static Pending pending(ResourceResolver resolver) {
        return pending(resolver.getResource(PATH));
    }

    private static Marker marker(Resource node) {
        Instant at = time(node, AT);
        return at == null ? null : new Marker(at, node.getValueMap().get(BY, ""));
    }

    private static Pending pending(Resource node) {
        if (node == null) {
            return null;
        }
        String id = node.getValueMap().get(D_ID, String.class);
        Instant requested = time(node, D_REQUESTED);
        Instant runAt = time(node, D_RUN_AT);
        if (id == null || requested == null || runAt == null) {
            return null;
        }
        return new Pending(id, node.getValueMap().get(D_BY, ""), requested, runAt);
    }

    private static Outcome outcome(Resource node) {
        String kind = node == null ? null : node.getValueMap().get(O_KIND, String.class);
        Instant at = time(node, O_AT);
        if (kind == null || at == null) {
            return null;
        }
        return new Outcome(kind, at, time(node, O_REFRESH_AT), node.getValueMap().get(O_REFRESH_TRIGGER, String.class),
                node.getValueMap().get(O_REASON, String.class));
    }

    private static Instant time(Resource node, String name) {
        String text = node == null ? null : node.getValueMap().get(name, String.class);
        if (text == null) {
            return null;
        }
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    // ----------------------------------------------------------------------------------------------------------------- write

    /** Records an accepted manual refresh. */
    static void write(ResourceResolver resolver, Instant at, String by) throws PersistenceException {
        Map<String, Object> set = new LinkedHashMap<String, Object>();
        set.put(AT, at.toString());
        set.put(BY, by == null ? "" : by);
        update(resolver, set);
    }

    /** Records a waiting refresh (and forgets what happened to the one before). */
    static void setPending(ResourceResolver resolver, Pending p) throws PersistenceException {
        Map<String, Object> set = new LinkedHashMap<String, Object>();
        set.put(D_ID, p.id);
        set.put(D_BY, p.by == null ? "" : p.by);
        set.put(D_REQUESTED, p.requestedAt.toString());
        set.put(D_RUN_AT, p.runAt.toString());
        update(resolver, set, O_KIND, O_AT, O_REFRESH_AT, O_REFRESH_TRIGGER, O_REASON);
    }

    /** Ends the waiting refresh with an outcome (null leaves no outcome behind): it ran, was not needed, was cancelled or failed. */
    static void finish(ResourceResolver resolver, Outcome outcome) throws PersistenceException {
        update(resolver, outcomeProps(outcome), D_ID, D_BY, D_REQUESTED, D_RUN_AT);
    }

    /**
     * The waiting refresh starts now: in one save, the time counts as the last manual refresh (the window starts again from here),
     * the waiting request is gone and the outcome is "ran".
     */
    static void startWaiting(ResourceResolver resolver, Instant at, String by) throws PersistenceException {
        Map<String, Object> set = outcomeProps(Outcome.of("ran", at));
        set.put(AT, at.toString());
        set.put(BY, by == null ? "" : by);
        update(resolver, set, D_ID, D_BY, D_REQUESTED, D_RUN_AT);
    }

    private static Map<String, Object> outcomeProps(Outcome o) {
        Map<String, Object> set = new LinkedHashMap<String, Object>();
        if (o != null) {
            set.put(O_KIND, o.kind);
            set.put(O_AT, o.at.toString());
            if (o.refreshAt != null) {
                set.put(O_REFRESH_AT, o.refreshAt.toString());
            }
            if (o.refreshTrigger != null) {
                set.put(O_REFRESH_TRIGGER, o.refreshTrigger);
            }
            if (o.reason != null) {
                set.put(O_REASON, o.reason);
            }
        }
        return set;
    }

    /** Puts the previous record of the last manual refresh back (or removes it) when the run could not be queued after all. */
    static void restore(ResourceResolver resolver, Marker previous) {
        try {
            if (previous == null) {
                update(resolver, new LinkedHashMap<String, Object>(), AT, BY);
            } else {
                write(resolver, previous.at, previous.by);
            }
        } catch (PersistenceException | RuntimeException e) {
            // the window then simply stays closed for the interval; nothing else depends on it
            resolver.revert();
        }
    }

    /** Sets the given properties and removes the named ones, in one save. Properties that are not there are skipped. */
    private static void update(ResourceResolver resolver, Map<String, Object> set, String... remove) throws PersistenceException {
        Resource node = resolver.getResource(PATH);
        if (node == null) {
            if (set.isEmpty()) {
                return; // nothing is stored, so there is nothing to remove
            }
            ResourceUtil.getOrCreateResource(resolver, SettingsStore.ROOT, "sling:Folder", "sling:Folder", false);
            node = ResourceUtil.getOrCreateResource(resolver, PATH, "nt:unstructured", "sling:Folder", false);
        }
        ModifiableValueMap map = node.adaptTo(ModifiableValueMap.class);
        if (map == null) {
            throw new PersistenceException("The record of manual refreshes cannot be changed by this user");
        }
        for (String name : remove) {
            map.remove(name);
        }
        map.putAll(set);
        resolver.commit();
    }
}
