package com.dept.addons.core.audit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditStage;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Instant;
import org.apache.sling.api.resource.PersistenceException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class RunStoreTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    private final AemContext context = new AemContext();

    @Test
    void aNewRunIsQueuedWithItsRequest() throws PersistenceException {
        AuditFixtures.repository(context);
        AuditRun created = RunStore.create(context.resourceResolver(), AuditFixtures.usage("author1"), NOW);
        AuditRun run = RunStore.find(context.resourceResolver(), created.getId());
        assertTrue(created.getId().startsWith("20261201-100000-"));
        assertEquals(RunState.QUEUED, run.getState());
        assertEquals(AuditStage.PREPARE, run.getStage());
        assertEquals("author1", run.getRequestedBy());
        assertEquals(NOW, run.getCreatedAt());
        assertEquals(AuditFixtures.usage("author1").getContentRoots(), run.getRequest(AuditLimits.DEFAULTS).getContentRoots());
        assertNull(run.getStartedAt());
    }

    @Test
    void theNewestRunComesFirst() throws PersistenceException {
        AuditFixtures.repository(context);
        String older = RunStore.create(context.resourceResolver(), AuditFixtures.usage("a"), NOW).getId();
        String newer = RunStore.create(context.resourceResolver(), AuditFixtures.usage("a"), NOW.plusSeconds(5)).getId();
        assertEquals(newer, RunStore.list(context.resourceResolver()).get(0).getId());
        assertEquals(older, RunStore.list(context.resourceResolver()).get(1).getId());
    }

    @Test
    void onlyAPlainIdFindsARun() {
        AuditFixtures.repository(context);
        for (String bad : new String[] {null, "", "..", "../gate", "a/b"}) {
            assertNull(RunStore.find(context.resourceResolver(), bad), String.valueOf(bad));
        }
    }

    @Test
    void aFinishedRunCannotBeStopped() throws PersistenceException {
        AuditFixtures.repository(context);
        String id = RunStore.create(context.resourceResolver(), AuditFixtures.usage("a"), NOW).getId();
        RunStore.find(context.resourceResolver(), id).finish(RunState.FAILED, "x", NOW);
        context.resourceResolver().commit();
        assertFalse(RunStore.requestStop(context.resourceResolver(), id, "lead"));
        assertFalse(RunStore.requestStop(context.resourceResolver(), "unknown", "lead"));
    }

    @Test
    void aRecordWithoutAReadableStateCountsAsFailed() {
        AuditFixtures.repository(context);
        context.create().resource(RunStore.ROOT + "/broken", "state", "SOMETHING");
        assertEquals(RunState.FAILED, RunStore.find(context.resourceResolver(), "broken").getState());
    }

    @Test
    void withoutItsFolderNothingIsStored() {
        assertThrows(PersistenceException.class,
                () -> RunStore.create(context.resourceResolver(), AuditFixtures.usage("a"), NOW));
    }
}
