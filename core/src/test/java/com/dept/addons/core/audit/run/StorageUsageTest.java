package com.dept.addons.core.audit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFixtures;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import javax.jcr.Node;
import javax.jcr.Session;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** On a real repository (in memory), where sizes come from the stored values. */
@ExtendWith(AemContextExtension.class)
class StorageUsageTest {

    private static final Instant NOW = Instant.parse("2026-12-01T03:30:00Z");

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);

    private ResourceResolver resolver() {
        return context.resourceResolver();
    }

    @BeforeEach
    void folders() throws Exception {
        Session session = resolver().adaptTo(Session.class);
        Node node = session.getRootNode();
        for (String name : RunStore.ROOT.substring(1).split("/")) {
            node = node.hasNode(name) ? node.getNode(name) : node.addNode(name, "nt:unstructured");
        }
        session.save();
    }

    @Test
    void nothingIsKnownBeforeTheFirstMeasurement() {
        assertNull(StorageUsage.read(resolver()));
    }

    @Test
    void filesCountForTheTotalAndForTheProjectsOfTheirRun() throws Exception {
        long empty = StorageUsage.measure(resolver(), 100000, NOW).bytes;
        String id = RunStore.create(resolver(), AuditFixtures.usage("author1"), NOW).getId();
        RunFiles.writeBinary(resolver(), id, "Technical-Audit.xlsx", "application/octet-stream",
                new ByteArrayInputStream(new byte[50000]));
        StorageUsage usage = StorageUsage.measure(resolver(), 100000, NOW);
        assertTrue(usage.bytes >= empty + 50000 && usage.bytes < empty + 60000, usage.bytes + " after " + empty);
        assertTrue(usage.projectBytes.get("brand-a") >= 50000);
        assertFalse(usage.overLimit);

        StorageUsage tight = StorageUsage.measure(resolver(), 40000, NOW.plusSeconds(60));
        assertTrue(tight.overLimit);
        StorageUsage read = StorageUsage.read(resolver());
        assertTrue(read.overLimit);
        assertEquals(40000, read.limitBytes);
        assertEquals(NOW.plusSeconds(60), read.measuredAt);
        assertEquals(tight.projectBytes, read.projectBytes);
    }
}
