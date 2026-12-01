package com.dept.addons.core.audit.settings;

import com.dept.addons.core.common.settings.VersionedSettings;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ValueMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The audit settings under {@value #PATH}: how long runs are kept, and whether and to whom a summary is emailed. Anything
 * else stored there is ignored, and removed by the next save. Saving uses the caller's resolver, so only people the repository lets write there (the audit administrators) can change
 * them; the version is an optimistic lock.
 */
public final class AuditSettingsStore {

    /** Created by repoinit. */
    public static final String ROOT = "/conf/dept-addons/component-audit";
    public static final String PATH = ROOT + "/settings";

    private static final String MODIFIED = "jcr:lastModified";
    private static final String MODIFIED_BY = "jcr:lastModifiedBy";
    private static final Logger LOG = LoggerFactory.getLogger(AuditSettingsStore.class);
    /** The audit has no list of its own; the node name is that of an earlier version, so that a save empties it. */
    private static final VersionedSettings STORE = new VersionedSettings(ROOT, "benchmarks");

    private AuditSettingsStore() {
    }

    /** The settings with what the console shows beside them. */
    public static final class Stored {
        public final AuditSettings settings;
        /** To be given back when saving; 0 while nothing was saved. */
        public final long version;
        /** Who saved last, or null. */
        public final String lastModifiedBy;
        public final Instant lastModified;

        private Stored(AuditSettings settings, long version, String lastModifiedBy, Instant lastModified) {
            this.settings = settings;
            this.version = version;
            this.lastModifiedBy = lastModifiedBy;
            this.lastModified = lastModified;
        }
    }

    /** What was saved about keeping runs; a value is null when none was saved, or the saved one is out of range. */
    public static final class Retention {
        public final Integer keepRuns;
        public final Integer keepDays;

        private Retention(Integer keepRuns, Integer keepDays) {
            this.keepRuns = keepRuns;
            this.keepDays = keepDays;
        }
    }

    /** The saved settings; the defaults for whatever was not saved. */
    public static Stored read(ResourceResolver resolver) {
        AuditSettings settings = new AuditSettings();
        VersionedSettings.Stored saved = STORE.load(resolver);
        if (saved == null) {
            return new Stored(settings, 0L, null, null);
        }
        ValueMap values = resolver.getResource(PATH).getValueMap();
        Retention retention = retention(resolver);
        if (retention.keepRuns != null) {
            settings.keepRuns = retention.keepRuns.intValue();
        }
        if (retention.keepDays != null) {
            settings.keepDays = retention.keepDays.intValue();
        }
        settings.emailEnabled = values.get("emailEnabled", Boolean.FALSE).booleanValue();
        for (String recipient : values.get("emailRecipients", new String[0])) {
            settings.emailRecipients.add(recipient);
        }
        Calendar modified = values.get(MODIFIED, Calendar.class);
        return new Stored(settings, saved.version(), values.get(MODIFIED_BY, String.class),
                modified == null ? null : modified.toInstant());
    }

    public static Retention retention(ResourceResolver resolver) {
        ValueMap values = resolver.getResource(PATH) == null ? ValueMap.EMPTY : resolver.getResource(PATH).getValueMap();
        return new Retention(
                within(values.get("keepRuns", Long.class), AuditSettingsValidator.MIN_KEEP_RUNS, AuditSettingsValidator.MAX_KEEP_RUNS),
                within(values.get("keepDays", Long.class), AuditSettingsValidator.MIN_KEEP_DAYS, AuditSettingsValidator.MAX_KEEP_DAYS));
    }

    private static Integer within(Long value, int min, int max) {
        return value == null || value.longValue() < min || value.longValue() > max ? null : Integer.valueOf(value.intValue());
    }

    /**
     * Every problem with the settings; empty when they may be saved.
     *
     * @param allowedEmailDomains the domains this environment may send to; empty means none
     */
    public static List<ValidationIssue> validate(ResourceResolver caller, AuditSettings settings,
            Collection<String> allowedEmailDomains) {
        return AuditSettingsValidator.validate(settings, allowedEmailDomains);
    }

    /**
     * Validates and saves the settings as the caller, commits, and returns the new version.
     *
     * @throws InvalidSettingsException when something is wrong; nothing is saved
     * @throws VersionedSettings.Conflict when someone else saved since {@code expectedVersion} was read
     * @throws PersistenceException when the repository refuses, for instance because the caller may not write
     */
    public static long save(ResourceResolver caller, AuditSettings settings, long expectedVersion,
            Collection<String> allowedEmailDomains)
            throws InvalidSettingsException, VersionedSettings.Conflict, PersistenceException {
        List<ValidationIssue> issues = validate(caller, settings, allowedEmailDomains);
        if (!issues.isEmpty()) {
            throw new InvalidSettingsException(issues);
        }
        Map<String, Object> properties = new LinkedHashMap<String, Object>();
        properties.put("keepRuns", Long.valueOf(settings.keepRuns));
        properties.put("keepDays", Long.valueOf(settings.keepDays));
        properties.put("emailEnabled", Boolean.valueOf(settings.emailEnabled));
        List<String> recipients = new ArrayList<String>();
        if (settings.emailRecipients != null) {
            for (String recipient : settings.emailRecipients) {
                recipients.add(trimmed(recipient));
            }
        }
        properties.put("emailRecipients", recipients.toArray(new String[0]));
        properties.put(MODIFIED, Calendar.getInstance());
        properties.put(MODIFIED_BY, caller.getUserID() == null ? "" : caller.getUserID());
        long version = STORE.save(caller, properties,
                Collections.<String, Map<String, Object>>emptyMap(), expectedVersion);
        LOG.info("Component Audit settings saved (version {})", Long.valueOf(version));
        return version;
    }

    private static String trimmed(String value) {
        return value == null ? "" : value.trim();
    }
}
