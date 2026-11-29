package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.time.Duration;
import java.time.Instant;
import javax.jcr.Node;
import javax.jcr.Session;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.api.resource.ResourceResolverFactory;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Two Author pods passing the gate at the same moment, on a real Oak repository (in memory) with two sessions. The second
 * pod reads the gate before the first one saves and saves after it: Oak must reject that save, so the run does not start.
 */
@ExtendWith(AemContextExtension.class)
class AuditGateConcurrencyTest {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final Duration STALE = Duration.ofHours(3);
    private static final RunCap PLENTY = RunCap.of(5, 24);

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);

    @Test
    @SuppressWarnings("deprecation") // the test needs a second session on the same repository
    void whenTwoRunsPassTheGateAtOnceTheRepositoryLetsOnlyOneIn() throws Exception {
        Session setUp = context.resourceResolver().adaptTo(Session.class);
        Node gate = setUp.getRootNode().addNode("var").addNode("dept-addons").addNode("audit").addNode("gate", "nt:unstructured");
        gate.setProperty("jcr:title", "gate");
        setUp.save();

        ResourceResolverFactory factory = context.getService(ResourceResolverFactory.class);
        try (final ResourceResolver first = factory.getAdministrativeResourceResolver(null);
                ResourceResolver second = factory.getAdministrativeResourceResolver(null)) {
            // control: on its own, the second session passes the gate, so a refusal below comes from the other save
            assertEquals(AuditGate.Outcome.ENTERED, AuditGate.enter(second, "control", PLENTY, STALE, NOW).outcome);
            AuditGate.release(second, "control");

            final AuditGate.Outcome[] firstOutcome = new AuditGate.Outcome[1];
            ResourceResolver late = mock(ResourceResolver.class, delegatesTo(second));
            doAnswer(call -> {
                // the other pod passes between this pod's read and its save
                firstOutcome[0] = AuditGate.enter(first, "first", PLENTY, STALE, NOW).outcome;
                second.commit();
                return null;
            }).when(late).commit();

            AuditGate.Outcome lateOutcome = AuditGate.enter(late, "second", PLENTY, STALE, NOW).outcome;

            assertEquals(AuditGate.Outcome.ENTERED, firstOutcome[0]);
            assertEquals(AuditGate.Outcome.UNAVAILABLE, lateOutcome);
            first.refresh();
            assertEquals("first", AuditGate.holder(first));
            assertEquals(2, first.getResource(AuditGate.PATH).getValueMap().get("runs", String[].class).length);
        }
    }
}
