package com.dept.addons.core.audit.component;

import static com.dept.addons.core.audit.component.ComponentFixtures.component;
import static com.dept.addons.core.audit.component.ComponentFixtures.dialog;
import static com.dept.addons.core.audit.component.ComponentFixtures.file;
import static com.dept.addons.core.audit.component.ComponentFixtures.node;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.dept.addons.core.common.run.RunBudget;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.io.IOException;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Map;
import org.apache.sling.api.resource.Resource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class FingerprintsTest {

    private final AemContext context = new AemContext();

    /** The same hero as two projects would hold it: other title, group, dates, line endings and project name. */
    private Resource hero(String project, String name, String title) {
        String path = "/apps/" + project + "/components/" + name;
        component(context, path, "jcr:title", title, "componentGroup", title, "jcr:created", Calendar.getInstance());
        dialog(context, path, "./title");
        file(context, path + "/" + name + ".html",
                "<div class=\"" + project + "-hero\">" + ("brand-a".equals(project) ? "\r\n" : "\n") + "</div>\n");
        file(context, path + "/logo.png", project);
        node(context, path + "/cq:editConfig", "cq:EditConfig", "cq:actions", project);
        node(context, path + "/clientlibs", "sling:Folder");
        node(context, path + "/clientlibs/site", "cq:ClientLibraryFolder", "categories", new String[] {project + ".hero"});
        file(context, path + "/clientlibs/site/js.txt", project);
        file(context, path + "/clientlibs/site/hero.js", "init();");
        return context.resourceResolver().getResource(path);
    }

    private Map<String, String> of(Resource component, String project) throws IOException {
        ComponentFixtures.commit(context);
        return Fingerprints.of(component, project, RunBudget.standard(60000, 100000));
    }

    @Test
    void theFilesAreNamedAsAemWritesThem() throws IOException {
        assertEquals(new HashSet<String>(Arrays.asList(".content.xml", "_cq_dialog/.content.xml", "__NAME__.html",
                "clientlibs/.content.xml", "clientlibs/site/.content.xml", "clientlibs/site/hero.js")),
                of(hero("brand-a", "hero", "Hero"), "brand-a").keySet());
    }

    @Test
    void aCopyInAnotherProjectComparesEqual() throws IOException {
        Resource a = hero("brand-a", "hero", "Hero A");
        Resource b = hero("brand-b", "banner", "Hero B");
        assertEquals(of(a, "brand-a"), of(b, "brand-b"));
    }

    @Test
    void aChangeAnywhereInADialogShows() throws IOException {
        Resource a = hero("brand-a", "hero", "Hero");
        Resource b = hero("brand-b", "hero", "Hero");
        node(context, b.getPath() + "/cq:dialog/content/items/tabs/items/two/extra", "nt:unstructured", "name", "./extra");
        Map<String, String> left = of(a, "brand-a");
        Map<String, String> right = of(b, "brand-b");
        assertNotEquals(left.get("_cq_dialog/.content.xml"), right.get("_cq_dialog/.content.xml"));
        assertEquals(left.get("__NAME__.html"), right.get("__NAME__.html"));
    }

    @Test
    void theTextFiveAndTheNumberFiveDiffer() throws IOException {
        component(context, "/apps/x/components/a", "limit", "5");
        component(context, "/apps/x/components/b", "limit", Long.valueOf(5));
        assertNotEquals(of(context.resourceResolver().getResource("/apps/x/components/a"), "x"),
                of(context.resourceResolver().getResource("/apps/x/components/b"), "x"));
    }

    @Test
    void trimmingIsAsInTheReferenceEngine() {
        assertEquals("a b", Fingerprints.trim("﻿  a b \n\t"));
        assertEquals("e3b0c44298fc1c14", Fingerprints.hash(new byte[0]));
    }
}
