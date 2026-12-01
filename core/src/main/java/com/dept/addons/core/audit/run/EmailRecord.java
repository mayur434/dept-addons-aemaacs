package com.dept.addons.core.audit.run;

import java.time.Instant;
import org.apache.sling.api.resource.PersistenceException;
import org.apache.sling.api.resource.ResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Records on a run that its summary was not emailed. The console shows it; no message is sent about it. */
public final class EmailRecord {

    private static final Logger LOG = LoggerFactory.getLogger(EmailRecord.class);

    private EmailRecord() {
    }

    /**
     * Never throws: a failed email changes nothing else about a run.
     *
     * @param reason in words for people, without addresses or technical detail
     */
    public static void failed(ResourceResolver resolver, String runId, String reason, Instant now) {
        try {
            RunStore.recordEmail(resolver, runId, EmailState.FAILED, reason, 0, now);
        } catch (PersistenceException | RuntimeException e) {
            LOG.warn("Audit run {}: the failed email could not be recorded", runId, e);
            resolver.revert();
        }
    }
}
