package com.dept.addons.core.inventory.console;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceUtil;

/**
 * Remembers when the last manual refresh was accepted, in the add-on's own area ({@code /conf/dept-addons/component-inventory/state}).
 * It is written before the run is queued, in the same step that checks the limit, so two presses within the same second cannot both
 * pass, and it is read again after a restart or on another Author instance, which the job history alone would not guarantee. The
 * person who presses Refresh now already needs write access to that area, so the caller's own resolver is used.
 */
final class ManualRefreshState {

    static final String PATH = SettingsStore.ROOT + "/state";
    private static final String AT = "lastManualRefreshAt";
    private static final String BY = "lastManualRefreshBy";

    /** When and by whom the last manual refresh was accepted. */
    static final class Marker {
        final Instant at;
        final String by;

        Marker(Instant at, String by) {
            this.at = at;
            this.by = by;
        }
    }

    private ManualRefreshState() {
    }

    /** The last accepted manual refresh, or null when there is none or the record cannot be read. */
    static Marker read(ResourceResolver resolver) {
        Resource node = resolver.getResource(PATH);
        if (node == null) {
            return null;
        }
        String at = node.getValueMap().get(AT, String.class);
        if (at == null) {
            return null;
        }
        try {
            return new Marker(Instant.parse(at), node.getValueMap().get(BY, ""));
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    static void write(ResourceResolver resolver, Instant at, String by) throws PersistenceException {
        ResourceUtil.getOrCreateResource(resolver, SettingsStore.ROOT, "sling:Folder", "sling:Folder", false);
        Resource node = ResourceUtil.getOrCreateResource(resolver, PATH, "nt:unstructured", "sling:Folder", false);
        ModifiableValueMap map = node.adaptTo(ModifiableValueMap.class);
        if (map == null) {
            throw new PersistenceException("The record of the last refresh cannot be changed by this user");
        }
        map.put(AT, at.toString());
        map.put(BY, by == null ? "" : by);
        resolver.commit();
    }

    /** Puts the previous record back (or removes it) when the run could not be queued after all. */
    static void restore(ResourceResolver resolver, Marker previous) {
        try {
            if (previous == null) {
                Resource node = resolver.getResource(PATH);
                if (node != null) {
                    ModifiableValueMap map = node.adaptTo(ModifiableValueMap.class);
                    if (map != null) {
                        map.remove(AT);
                        map.remove(BY);
                        resolver.commit();
                    }
                }
            } else {
                write(resolver, previous.at, previous.by);
            }
        } catch (PersistenceException | RuntimeException e) {
            // the window then simply stays closed for the interval; nothing else depends on it
            resolver.revert();
        }
    }
}
