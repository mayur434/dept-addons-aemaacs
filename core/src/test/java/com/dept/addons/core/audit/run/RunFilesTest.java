package com.dept.addons.core.audit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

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
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.PageInfo;
import com.google.gson.Gson;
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
    void equalTextsOfASharedReadAreOneObject() throws Exception {
        ResourceResolver resolver = context.resourceResolver();
        Session session = resolver.adaptTo(Session.class);
        Node node = session.getRootNode();
        for (String name : RunStore.ROOT.substring(1).split("/")) {
            node = node.hasNode(name) ? node.getNode(name) : node.addNode(name, "nt:unstructured");
        }
        session.save();
        String id = RunStore.create(resolver, AuditFixtures.usage("author1"), Instant.now()).getId();
        AuditResult result = new AuditResult();
        ComponentUsage usage = new ComponentUsage();
        usage.resourceType = "a/components/text";
        usage.pages.add("/content/a/en");
        usage.pages.add(null);
        result.usage.add(usage);
        PageInfo page = new PageInfo();
        page.path = "/content/a/en";
        page.components.put("a/components/text", 3);
        result.pages.add(page);
        RunFiles.write(resolver, id, AuditResult.FILE, result);

        AuditResult read = RunFiles.readShared(resolver, id, AuditResult.FILE, AuditResult.class);
        assertSame(read.pages.get(0).path, read.usage.get(0).pages.get(0));
        assertSame(read.usage.get(0).resourceType, read.pages.get(0).components.keySet().iterator().next());
        assertEquals(new Gson().toJson((Object) RunFiles.read(resolver, id, AuditResult.FILE, AuditResult.class)),
                new Gson().toJson(read));
        assertNull(RunFiles.readShared(resolver, id, "missing.json.gz", AuditResult.class));
    }

    @Test
    void linesAreSavedWithTheNextCommitAndReadOneByOne() throws Exception {
        ResourceResolver resolver = context.resourceResolver();
        Session session = resolver.adaptTo(Session.class);
        Node node = session.getRootNode();
        for (String name : RunStore.ROOT.substring(1).split("/")) {
            node = node.hasNode(name) ? node.getNode(name) : node.addNode(name, "nt:unstructured");
        }
        session.save();
        String id = RunStore.create(resolver, AuditFixtures.usage("author1"), Instant.now()).getId();
        List<String> values = Arrays.asList("first", "two\nlines \u2028 and more", "");

        RunFiles.writeLines(resolver, id, "stage-data/part-1.ndjson.gz", values);
        resolver.revert();
        List<String> read = new java.util.ArrayList<String>();
        org.junit.jupiter.api.Assertions.assertFalse(RunFiles.readLines(resolver, id, "stage-data/part-1.ndjson.gz", String.class,
                read::add), "not saved without a commit");

        RunFiles.writeLines(resolver, id, "stage-data/part-1.ndjson.gz", values);
        RunFiles.writeLines(resolver, id, "stage-data/part-2.ndjson.gz", Arrays.asList("last"));
        RunFiles.write(resolver, id, "stage-data/state.json.gz", "two parts");
        resolver.revert();
        org.junit.jupiter.api.Assertions.assertTrue(RunFiles.readLines(resolver, id, "stage-data/part-1.ndjson.gz", String.class,
                read::add));
        RunFiles.readLines(resolver, id, "stage-data/part-2.ndjson.gz", String.class, read::add);
        assertEquals(Arrays.asList("first", "two\nlines \u2028 and more", "", "last"), read);
    }

    @Test
    void thereAreNoFilesForARunThatDoesNotExist() {
        org.junit.jupiter.api.Assertions.assertThrows(IOException.class,
                () -> RunFiles.write(context.resourceResolver(), "nothing", "result.json.gz", "x"));
    }
}
