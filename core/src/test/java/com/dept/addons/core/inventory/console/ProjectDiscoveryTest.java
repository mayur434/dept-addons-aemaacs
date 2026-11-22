package com.dept.addons.core.inventory.console;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.dept.addons.core.inventory.settings.ProjectSettings;
import com.dept.addons.core.support.TestAem;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class ProjectDiscoveryTest {

    private final AemContext context = new AemContext();

    private void component(String path) {
        context.create().resource(path, "jcr:primaryType", "cq:Component", "componentGroup", "G");
    }

    private List<String> names() {
        List<String> out = new ArrayList<String>();
        for (ProjectSettings p : ProjectDiscovery.candidates(TestAem.resolverWithComponentList(context))) {
            out.add(p.name);
        }
        return out;
    }

    @Test
    void listsTheCustomAppsThatHoldComponentsInNameOrder() {
        component("/apps/zeta/components/content/a");
        component("/apps/Acme/components/structure/header/v1/header");
        component("/apps/beta/components/b");
        assertEquals(Arrays.asList("Acme", "beta", "zeta"), names());
    }

    @Test
    void platformFoldersAndLibsAreNotProjects() {
        component("/apps/cq/components/x");
        component("/apps/wcm/components/y");
        component("/libs/core/wcm/components/z/z");
        component("/apps/acme/components/content/a");
        assertEquals(Arrays.asList("acme"), names());
    }

    @Test
    void anAppWithoutComponentsIsNotOffered() {
        context.create().resource("/apps/clientlibs-only/clientlibs/x", "jcr:primaryType", "cq:ClientLibraryFolder");
        component("/apps/acme/components/content/a");
        assertEquals(Arrays.asList("acme"), names());
    }

    @Test
    void anInstanceWithoutCustomAppsHasNoCandidates() {
        assertEquals(0, names().size());
    }

    @Test
    void candidatesCarryTheNamingConventionDefaults() {
        component("/apps/acme/components/content/a");
        ProjectSettings p = ProjectDiscovery.candidates(TestAem.resolverWithComponentList(context)).get(0);
        assertEquals("/apps/acme/components", p.componentRoot());
        assertEquals("/content/acme", p.contentRoots.get(0));
    }
}
