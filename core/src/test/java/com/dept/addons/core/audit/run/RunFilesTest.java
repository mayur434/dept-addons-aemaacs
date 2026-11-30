package com.dept.addons.core.audit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.dept.addons.core.audit.AuditFixtures;
import com.dept.addons.core.audit.AuditStage;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import javax.jcr.Node;
import javax.jcr.Session;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * On a real Oak repository (in memory): there, unlike in the simple mocks, a node's properties are child resources too, so
 * a file or folder must not share its name with a property of the run record.
 */
@ExtendWith(AemContextExtension.class)
class RunFilesTest {

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);

    @Test
    @SuppressWarnings("unchecked")
    void stageDataIsStoredReadAndRemovedWithoutTouchingTheRecord() throws Exception {
        ResourceResolver resolver = context.resourceResolver();
        Session session = resolver.adaptTo(Session.class);
        Node node = session.getRootNode();
        for (String name : RunStore.ROOT.substring(1).split("/")) {
            node = node.hasNode(name) ? node.getNode(name) : node.addNode(name, "nt:unstructured");
        }
        session.save();
        String id = RunStore.create(resolver, AuditFixtures.usage("author1"), Instant.now()).getId();

        RunFiles.write(resolver, id, "stage-data/list.json.gz", Arrays.asList("old"));
        RunFiles.write(resolver, id, "stage-data/list.json.gz", Arrays.asList("new"));
        RunFiles.write(resolver, id, "result.json.gz", Arrays.asList("kept"));
        assertEquals(Arrays.asList("new"), RunFiles.read(resolver, id, "stage-data/list.json.gz", List.class));

        RunFiles.deleteStageData(resolver, id);
        resolver.commit();
        assertNull(RunFiles.read(resolver, id, "stage-data/list.json.gz", List.class));
        assertNotNull(RunFiles.read(resolver, id, "result.json.gz", List.class));
        assertEquals(AuditStage.PREPARE, RunStore.find(resolver, id).getStage());
    }

    @Test
    void thereAreNoFilesForARunThatDoesNotExist() {
        org.junit.jupiter.api.Assertions.assertThrows(IOException.class,
                () -> RunFiles.write(context.resourceResolver(), "nothing", "result.json.gz", "x"));
    }
}
