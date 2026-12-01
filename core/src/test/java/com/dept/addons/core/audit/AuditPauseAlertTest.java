package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** The alert about a pause is sent by one caller only. */
@ExtendWith(AemContextExtension.class)
class AuditPauseAlertTest {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");

    private final AemContext context = new AemContext();

    @Test
    void onlyOneCallerMaySendUntilItIsLostOrGivesItBack() throws Exception {
        context.create().resource(AuditGate.PATH);
        assertFalse(AuditPause.claimAlert(context.resourceResolver(), NOW), "nothing is paused");
        AuditPause.noteFailure(context.resourceResolver(), "a", "x", NOW);
        AuditPause.noteFailure(context.resourceResolver(), "b", "x", NOW);
        context.resourceResolver().commit();

        assertTrue(AuditPause.claimAlert(context.resourceResolver(), NOW));
        assertNull(AuditPause.read(context.resourceResolver()).alert, "being sent is not sent");
        assertFalse(AuditPause.claimAlert(context.resourceResolver(), NOW.plusSeconds(30)));
        assertTrue(AuditPause.claimAlert(context.resourceResolver(), NOW.plusSeconds(601)), "a lost sender is replaced");

        AuditPause.releaseAlert(context.resourceResolver());
        assertTrue(AuditPause.claimAlert(context.resourceResolver(), NOW.plusSeconds(602)));
        AuditPause.alertRaised(context.resourceResolver(), "workflow /var/x");
        assertFalse(AuditPause.claimAlert(context.resourceResolver(), NOW.plusSeconds(5000)));
        AuditPause.releaseAlert(context.resourceResolver());
        assertFalse(AuditPause.claimAlert(context.resourceResolver(), NOW.plusSeconds(5000)), "a sent alert is not given back");
    }
}
