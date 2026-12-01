package com.dept.addons.core.audit.content;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.AuditFocus;
import com.dept.addons.core.audit.AuditLimits;
import com.dept.addons.core.audit.AuditRequest;
import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.PageInfo;
import com.dept.addons.core.audit.result.TemplateInfo;
import com.dept.addons.core.audit.result.UnresolvedTemplate;
import com.dept.addons.core.audit.result.UnresolvedType;
import com.dept.addons.core.audit.run.RunState;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

/**
 * The oracle sample (docs/reference/oracle-sample): the same project and content, loaded into a repository, must give the
 * numbers the retired extension gave.
 */
@ExtendWith(AemContextExtension.class)
class OracleSampleTest {

    private static final Path SAMPLE = Paths.get("../docs/reference/oracle-sample");

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);

    @Test
    void theSampleGivesTheNumbersOfTheReferenceEngine() throws Exception {
        ContentFixtures repository = new ContentFixtures(context);
        load(repository, SAMPLE.resolve("project/ui.apps/src/main/content/jcr_root"));
        load(repository, SAMPLE.resolve("pkg/jcr_root"));

        String id = repository.run(AuditRequest.builder(AuditFocus.COMPLETE, "author1").project("demo")
                .contentRoot("/content/demo").build(AuditLimits.DEFAULTS));
        assertEquals(RunState.SUCCEEDED, repository.record(id).getState(), repository.record(id).getMessage());
        AuditResult result = repository.result(id);

        JsonObject expected = new JsonParser()
                .parse(new String(Files.readAllBytes(SAMPLE.resolve("expected-audit.json")), StandardCharsets.UTF_8))
                .getAsJsonObject();
        JsonObject summary = expected.getAsJsonObject("summary");
        JsonObject content = expected.getAsJsonObject("content");

        assertCount(summary, "totalComponents", result, "components");
        assertCount(summary, "usedComponents", result, "usedComponents");
        assertCount(summary, "unusedComponents", result, "unusedComponents");
        assertCount(summary, "indirectlyUsedComponents", result, "indirectComponents");
        assertCount(summary, "totalPages", result, "pages");
        assertCount(summary, "totalTemplates", result, "templates");
        assertCount(summary, "unusedTemplates", result, "unusedTemplates");
        assertCount(summary, "unresolvedResourceTypes", result, "unresolvedTypes");
        assertEquals(content.getAsJsonArray("unresolvedTemplates").size(), result.counts.get("unresolvedTemplates").intValue());

        for (JsonElement element : expected.getAsJsonArray("components")) {
            JsonObject component = element.getAsJsonObject();
            String type = component.get("resourceType").getAsString();
            ComponentUsage usage = usage(result, type);
            assertEquals(component.get("usageCount").getAsInt(), usage.instances, type);
            assertEquals(component.get("usageStatus").getAsString(), usage.status, type);
            assertEquals(component.get("pageCount").getAsInt(), usage.pages.size(), type);
            assertEquals(component.get("templateUsageCount").getAsInt(), usage.templates.size(), type);
            assertEquals(component.get("xfUsageCount").getAsInt(), usage.experienceFragments.size(), type);
            assertEquals(component.get("indirectUsageCount").getAsInt(), usage.indirectInstances, type);
            assertEquals(component.get("policyAllowed").getAsBoolean(), usage.policyAllowed, type);
            assertEquals(strings(component.getAsJsonArray("usagePages")), usage.pages, type);
            for (ComponentInfo read : result.components.components) {
                if (read.resourceType.equals(type)) {
                    assertEquals(component.get("classification").getAsString(), read.classification, type);
                }
            }
        }

        JsonArray pages = content.getAsJsonArray("pages");
        assertEquals(pages.size(), result.pages.size());
        for (int i = 0; i < pages.size(); i++) {
            JsonObject page = pages.get(i).getAsJsonObject();
            PageInfo found = result.pages.get(i);
            assertEquals(page.get("path").getAsString(), found.path);
            assertEquals(page.get("title").getAsString(), found.title);
            assertEquals(page.get("site").getAsString(), found.site);
            assertEquals(page.get("language").getAsString(), found.language);
            assertEquals(page.get("template").getAsString(), found.template);
            assertEquals(page.get("resourceType").getAsString(), found.resourceType);
            assertEquals(page.get("componentCount").getAsInt(), found.componentCount);
            assertEquals(strings(page.getAsJsonArray("components")), new ArrayList<String>(found.components.keySet()));
            assertEquals(strings(page.getAsJsonArray("unresolvedComponents")), found.unresolvedComponents);
        }

        JsonObject template = content.getAsJsonArray("templates").get(0).getAsJsonObject();
        TemplateInfo found = result.templates.get(0);
        assertEquals(template.get("path").getAsString(), found.path);
        assertEquals(template.get("title").getAsString(), found.title);
        assertEquals(template.get("kind").getAsString(), found.kind);
        assertEquals(template.get("status").getAsString(), found.status);
        assertEquals(strings(template.getAsJsonArray("structureComponents")), found.structureComponents);
        assertEquals(strings(template.getAsJsonArray("usedByPages")), found.usedByPages);

        JsonArray unresolved = content.getAsJsonArray("unresolvedResourceTypes");
        assertEquals(unresolved.size(), result.unresolvedTypes.size());
        for (int i = 0; i < unresolved.size(); i++) {
            JsonObject type = unresolved.get(i).getAsJsonObject();
            UnresolvedType mine = result.unresolvedTypes.get(i);
            assertEquals(type.get("resourceType").getAsString(), mine.resourceType);
            assertEquals(type.get("kind").getAsString(), mine.kind);
            assertEquals(type.get("count").getAsInt(), mine.count);
            assertEquals(type.get("pageCount").getAsInt(), mine.pageCount);
            assertEquals(strings(type.getAsJsonArray("pages")), mine.pages);
        }
        UnresolvedTemplate missing = result.unresolvedTemplates.get(0);
        assertEquals("/conf/demo/settings/wcm/templates/missing-template", missing.path);
        assertEquals(Collections.singletonList("/content/demo/en/about"), missing.pages);
        assertTrue(result.warnings.stream().anyMatch(w -> w.startsWith("1 template(s) used by 1 page(s) were not found")),
                result.warnings.toString());
    }

    private static void assertCount(JsonObject summary, String expected, AuditResult result, String count) {
        assertEquals(summary.get(expected).getAsInt(), result.counts.get(count).intValue(), expected);
    }

    private static ComponentUsage usage(AuditResult result, String type) {
        return result.usage.stream().filter(u -> u.resourceType.equals(type)).findFirst().get();
    }

    private static List<String> strings(JsonArray array) {
        List<String> out = new ArrayList<String>();
        for (JsonElement element : array) {
            out.add(element.getAsString());
        }
        return out;
    }

    /** The {@code .content.xml} and script files of a FileVault folder, as repository nodes. */
    private static void load(ContentFixtures repository, Path root) throws Exception {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            // a folder's own definition before what is inside it
            files = walk.filter(Files::isRegularFile).sorted((a, b) -> a.getParent().equals(b.getParent())
                    ? a.compareTo(b) : a.getParent().toString().compareTo(b.getParent().toString())).collect(Collectors.toList());
        }
        for (Path file : files) {
            // folder names use FileVault's spelling (_jcr_content), because Windows does not allow ":" in a file name
            String path = "/" + root.relativize(file.getParent()).toString().replace(File.separatorChar, '/')
                    .replace("_jcr_content", "jcr:content");
            if (file.getFileName().toString().equals(".content.xml")) {
                DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                element(repository, path, factory.newDocumentBuilder().parse(file.toFile()).getDocumentElement());
            } else {
                repository.file(path + "/" + file.getFileName(), new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
            }
        }
    }

    private static void element(ContentFixtures repository, String path, Element element) {
        List<Object> pairs = new ArrayList<Object>();
        String type = "nt:unstructured";
        NamedNodeMap attributes = element.getAttributes();
        for (int i = 0; i < attributes.getLength(); i++) {
            String name = attributes.item(i).getNodeName();
            if (name.equals("jcr:primaryType")) {
                type = attributes.item(i).getNodeValue();
            } else if (!name.startsWith("xmlns")) {
                pairs.add(name);
                pairs.add(attributes.item(i).getNodeValue());
            }
        }
        repository.typed(path, type, pairs.toArray());
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element) {
                element(repository, path + "/" + child.getNodeName(), (Element) child);
            }
        }
    }
}
