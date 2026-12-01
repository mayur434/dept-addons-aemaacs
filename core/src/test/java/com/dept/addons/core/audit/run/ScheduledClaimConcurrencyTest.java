package com.dept.addons.core.audit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditGate;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Instant;
import javax.jcr.Node;
import javax.jcr.Session;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Two people scheduling at the same moment, on a real Oak repository (in memory) with two sessions. Both find no waiting run;
 * Oak must reject the later save, so only one run is scheduled.
 */
@ExtendWith(AemContextExtension.class)
class ScheduledClaimConcurrencyTest {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final Instant LATER = NOW.plusSeconds(3600);

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);

    @Test
    @SuppressWarnings("deprecation") // the test needs a second session on the same repository
    void ofTwoRunsScheduledAtOnceOnlyOneIsStored() throws Exception {
        Session setUp = context.resourceResolver().adaptTo(Session.class);
        Node audit = setUp.getRootNode().addNode("var").addNode("dept-addons").addNode("audit");
        audit.addNode("gate", "nt:unstructured").setProperty("jcr:title", "gate");
        audit.addNode("runs", "nt:unstructured");
        setUp.save();

        ResourceResolverFactory factory = context.getService(ResourceResolverFactory.class);
        try (final ResourceResolver first = factory.getAdministrativeResourceResolver(null);
                ResourceResolver second = factory.getAdministrativeResourceResolver(null)) {
            // control: on its own the second session can schedule, also over a claim whose run is gone
            AuditGate.claimScheduled(second, "gone");
            second.commit();
            AuditRun control = RunStore.createScheduled(second, AuditFixtures.usage("a"), NOW, LATER);
            assertNotNull(control);
            RunStore.delete(second, control);
            second.commit();

            final AuditRun[] winner = new AuditRun[1];
            ResourceResolver late = mock(ResourceResolver.class, delegatesTo(second));
            doAnswer(call -> {
                // the other request schedules between this one's look and its save
                winner[0] = RunStore.createScheduled(first, AuditFixtures.usage("a"), NOW, LATER);
                second.commit();
                return null;
            }).when(late).commit();

            assertNull(RunStore.createScheduled(late, AuditFixtures.usage("b"), NOW, LATER));

            assertNotNull(winner[0]);
            first.refresh();
            assertEquals(1, RunStore.list(first).size());
            assertEquals(winner[0].getId(),
                    first.getResource(AuditGate.PATH).getValueMap().get("scheduledRunId", String.class));
        }
    }
}
