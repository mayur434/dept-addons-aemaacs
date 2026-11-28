package com.dept.addons.core.inventory.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import com.dept.addons.core.common.validation.ValidationIssue;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class RepositoryCheckTest {

    private final AemContext context = new AemContext();

    @BeforeEach
    void site() {
        context.create().resource("/content/dept-addons");
        context.create().resource("/apps/acme/components/content/hero", "jcr:primaryType", "cq:Component", "componentGroup", "G");
        context.create().resource("/content/acme");
        context.create().resource("/content/dam/acme");
        context.create().resource("/conf/acme");
    }

    private static InventorySettings settings(String parent, ProjectSettings... projects) {
        return new InventorySettings(1, "T", "", parent, "component-library", Arrays.asList(projects), ScheduleSettings.OFF, false,
                Collections.<String>emptyList(), WhereUsedMode.PUBLISHED, 100, 60);
    }

    private List<String> codes(InventorySettings s) {
        List<String> out = new ArrayList<String>();
        for (ValidationIssue i : RepositoryCheck.check(context.resourceResolver(), s)) {
            out.add(i.field + ":" + i.code);
        }
        return out;
    }

    @Test
    void settingsThatPointAtRealFoldersAreAccepted() {
        assertEquals(new ArrayList<String>(), codes(settings("/content/dept-addons", ProjectSettings.defaultsFor("acme"))));
    }

    @Test
    void aProjectWithoutAppsFolderOrComponentsIsRefused() {
        assertEquals(Arrays.asList("projects[0].name:apps-missing", "projects[0].contentRoots:not-found", "projects[0].damRoots:not-found",
                "projects[0].confRoots:not-found"), codes(settings("/content/dept-addons", ProjectSettings.defaultsFor("ghost"))));
        context.create().resource("/apps/empty/components/readme");
        context.create().resource("/content/empty");
        context.create().resource("/content/dam/empty");
        context.create().resource("/conf/empty");
        assertEquals(Arrays.asList("projects[0].name:no-components"), codes(settings("/content/dept-addons", ProjectSettings.defaultsFor("empty"))));
    }

    @Test
    void everyMissingFolderIsNamedAgainstItsOwnField() {
        ProjectSettings p = new ProjectSettings("acme", Arrays.asList("/content/acme", "/content/acme-eu"), Arrays.asList("/content/dam/nowhere"),
                Arrays.asList("/conf/acme", "/conf/lost"));
        assertEquals(Arrays.asList("projects[0].contentRoots:not-found", "projects[0].damRoots:not-found", "projects[0].confRoots:not-found"),
                codes(settings("/content/dept-addons", p)));
    }

    @Test
    void theIndexOfTheProjectIsInTheFieldName() {
        assertEquals(Arrays.asList("projects[1].name:apps-missing"),
                codes(settings("/content/dept-addons", ProjectSettings.defaultsFor("acme"), ProjectSettings.defaultsFor("ghost")))
                        .subList(0, 1));
    }

    @Test
    void theParentOfTheLibraryPageMustExist() {
        assertEquals(Arrays.asList("pageParentPath:not-found"), codes(settings("/content/elsewhere", ProjectSettings.defaultsFor("acme"))));
    }

    @Test
    void namesThatAreNotProjectsAreLeftToTheShapeCheck() {
        assertEquals(new ArrayList<String>(), codes(settings("/content/dept-addons", new ProjectSettings("cq", Arrays.asList("/content/cq"),
                Arrays.asList("/content/dam/cq"), Arrays.asList("/conf/cq")))));
        assertEquals(new ArrayList<String>(), codes(settings("/content/dept-addons", new ProjectSettings("../x", Arrays.asList("/content/x"),
                Arrays.asList("/content/dam/x"), Arrays.asList("/conf/x")))));
    }
}
