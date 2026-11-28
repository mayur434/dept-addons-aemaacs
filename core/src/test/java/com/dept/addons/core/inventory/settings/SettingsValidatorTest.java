package com.dept.addons.core.inventory.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.dept.addons.core.common.validation.ValidationIssue;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class SettingsValidatorTest {

    private static final Instant NOW = Instant.parse("2026-11-22T10:00:00Z");

    private static InventorySettings valid() {
        return with("Component Library", ProjectSettings.defaultsFor("acme"), ScheduleSettings.OFF);
    }

    private static InventorySettings with(String title, ProjectSettings p, ScheduleSettings sch) {
        return new InventorySettings(3, title, "All components of Acme", "/content/dept-addons", "component-library",
                Collections.singletonList(p), sch, false, Collections.singletonList(".hidden"), WhereUsedMode.PUBLISHED, 500, 60);
    }

    private static List<String> codes(InventorySettings s) {
        List<String> out = new ArrayList<String>();
        for (ValidationIssue i : SettingsValidator.validate(s, ZoneOffset.UTC, NOW)) {
            out.add(i.field + ":" + i.code);
        }
        return out;
    }

    @Test
    void conventionalSettingsAreValid() {
        assertEquals(new ArrayList<String>(), codes(valid()));
    }

    @Test
    void freshInstallHasNothingSelectedAndSaysSo() {
        assertEquals(Collections.singletonList("projects:required"), codes(InventorySettings.initial()));
    }

    @Test
    void titleIsRequiredAndBounded() {
        assertEquals(Collections.singletonList("title:required"), codes(with(" ", ProjectSettings.defaultsFor("acme"), ScheduleSettings.OFF)));
        char[] big = new char[121];
        Arrays.fill(big, 'x');
        assertEquals(Collections.singletonList("title:length"), codes(with(new String(big), ProjectSettings.defaultsFor("acme"), ScheduleSettings.OFF)));
        assertEquals(Collections.singletonList("title:characters"), codes(with("a\u0000b", ProjectSettings.defaultsFor("acme"), ScheduleSettings.OFF)));
    }

    @Test
    void projectNamesAndPlatformFoldersAreChecked() {
        assertTrue(codes(with("T", ProjectSettings.defaultsFor("wcm"), ScheduleSettings.OFF)).contains("projects[0].name:platform"));
        assertTrue(codes(with("T", ProjectSettings.defaultsFor("a/b"), ScheduleSettings.OFF)).contains("projects[0].name:name"));
        assertTrue(codes(with("T", ProjectSettings.defaultsFor(".."), ScheduleSettings.OFF)).contains("projects[0].name:name"));
    }

    @Test
    void everyRootIsRequiredAndMustBeInItsOwnTree() {
        ProjectSettings p = new ProjectSettings("acme", Collections.<String>emptyList(), Collections.singletonList("/content/acme"),
                Collections.singletonList("/conf/../content/x"));
        List<String> c = codes(with("T", p, ScheduleSettings.OFF));
        assertTrue(c.contains("projects[0].contentRoots:required"), c.toString());
        assertTrue(c.contains("projects[0].damRoots:path"), c.toString());
        assertTrue(c.contains("projects[0].confRoots:path"), c.toString());
    }

    @Test
    void duplicatesAreReported() {
        InventorySettings s = new InventorySettings(1, "T", "", "/content/dept-addons", "component-library",
                Arrays.asList(ProjectSettings.defaultsFor("acme"), ProjectSettings.defaultsFor("ACME")), ScheduleSettings.OFF, false,
                Collections.<String>emptyList(), WhereUsedMode.PUBLISHED, 500, 60);
        assertTrue(codes(s).contains("projects[1].name:duplicate"));
        ProjectSettings dup = new ProjectSettings("acme", Arrays.asList("/content/acme", "/content/acme"),
                Collections.singletonList("/content/dam/acme"), Collections.singletonList("/conf/acme"));
        assertTrue(codes(with("T", dup, ScheduleSettings.OFF)).contains("projects[0].contentRoots:duplicate"));
    }

    @Test
    void scheduleIsOnlyCheckedWhenEnabled() {
        assertEquals(new ArrayList<String>(), codes(with("T", ProjectSettings.defaultsFor("acme"), new ScheduleSettings(false, "garbage"))));
        assertEquals(Collections.singletonList("schedule.cron:cron"), codes(with("T", ProjectSettings.defaultsFor("acme"), new ScheduleSettings(true, "garbage"))));
        assertEquals(Collections.singletonList("schedule.cron:cron"), codes(with("T", ProjectSettings.defaultsFor("acme"), new ScheduleSettings(true, "0 */5 * * * ?"))));
        assertEquals(new ArrayList<String>(), codes(with("T", ProjectSettings.defaultsFor("acme"), new ScheduleSettings(true, "0 0 2 * * ?"))));
    }

    @Test
    void pageParentAndNameAreChecked() {
        InventorySettings s = new InventorySettings(1, "T", "", "/content/dam/x", "My Page", Collections.singletonList(ProjectSettings.defaultsFor("acme")),
                ScheduleSettings.OFF, false, Collections.<String>emptyList(), WhereUsedMode.PUBLISHED, 500, 60);
        List<String> c = codes(s);
        assertTrue(c.contains("pageParentPath:path"), c.toString());
        assertTrue(c.contains("pageName:name"), c.toString());
    }

    @Test
    void limitsAreEnforced() {
        InventorySettings s = new InventorySettings(1, "T", "", "/content/dept-addons", "component-library", Collections.singletonList(ProjectSettings.defaultsFor("acme")),
                ScheduleSettings.OFF, false, Collections.<String>emptyList(), WhereUsedMode.ALL, 0, 1000);
        List<String> c = codes(s);
        assertTrue(c.contains("pageCap:range") && c.contains("maxRunMinutes:range"), c.toString());
    }

    private static InventorySettings withOptions(java.util.List<String> names, java.util.List<String> superTypes, java.util.Set<DetailSection> sections) {
        return new InventorySettings(3, "T", "", "/content/dept-addons", "component-library", Collections.singletonList(ProjectSettings.defaultsFor("acme")),
                ScheduleSettings.OFF, false, Collections.<String>emptyList(), WhereUsedMode.PUBLISHED, 500, 60, true, names, superTypes, sections);
    }

    @Test
    void atLeastOneDetailSectionIsRequired() {
        assertEquals(Arrays.asList("detailSections:required"),
                codes(withOptions(Collections.<String>emptyList(), Collections.<String>emptyList(), java.util.EnumSet.noneOf(DetailSection.class))));
        assertEquals(new ArrayList<String>(),
                codes(withOptions(Arrays.asList("section", "content/spacer"), Arrays.asList("layoutblock"), java.util.EnumSet.of(DetailSection.BUSINESS))));
    }

    @Test
    void hiddenNamesAndSuperTypesMustBeSensible() {
        assertEquals(Arrays.asList("hiddenComponents:value"),
                codes(withOptions(Arrays.asList("ok", " "), Collections.<String>emptyList(), java.util.EnumSet.allOf(DetailSection.class))));
        assertEquals(Arrays.asList("hiddenSuperTypes:value"),
                codes(withOptions(Collections.<String>emptyList(), Arrays.asList("../x"), java.util.EnumSet.allOf(DetailSection.class))));
    }
}
