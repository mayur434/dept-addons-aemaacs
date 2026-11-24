package com.dept.addons.core.inventory.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class SettingsJsonTest {

    private static final String VALID = "{\"version\":4,\"title\":\"Acme Library\",\"description\":\"All of Acme\","
            + "\"pageParentPath\":\"/content/dept-addons\",\"pageName\":\"component-library\",\"publishEnabled\":true,"
            + "\"schedule\":{\"enabled\":true,\"cron\":\"0 0 2 * * ?\"},\"excludedGroups\":[\".hidden\",\"Internal\"],"
            + "\"whereUsed\":\"PUBLISHED\",\"pageCap\":250,\"maxRunMinutes\":30,"
            + "\"projects\":[{\"name\":\"acme\",\"contentRoots\":[\"/content/acme\"],\"damRoots\":[\"/content/dam/acme\"],\"confRoots\":[\"/conf/acme\"]}]}";

    @Test
    void parsesWhatTheConsoleSends() throws Exception {
        InventorySettings s = SettingsJson.parse(VALID);
        assertEquals(4, s.version);
        assertEquals("Acme Library", s.title);
        assertEquals(true, s.publishEnabled);
        assertEquals(true, s.schedule.enabled);
        assertEquals("0 0 2 * * ?", s.schedule.cron);
        assertEquals(Arrays.asList(".hidden", "Internal"), s.excludedGroups);
        assertEquals(250, s.pageCap);
        assertEquals("acme", s.projects.get(0).name);
        assertEquals("/apps/acme/components", s.projects.get(0).componentRoot());
        assertEquals(Collections.emptyList(), SettingsValidator.validate(s, ZoneOffset.UTC, Instant.parse("2026-11-22T10:00:00Z")));
    }

    @Test
    void whatWasSavedComesBackIdentically() throws Exception {
        InventorySettings s = SettingsJson.parse(VALID);
        assertEquals(SettingsJson.toJson(s), SettingsJson.toJson(SettingsJson.parse(SettingsJson.toJson(s))));
    }

    @Test
    void missingOptionalFieldsTakeTheDefaults() throws Exception {
        InventorySettings s = SettingsJson.parse("{\"title\":\"T\"}");
        assertEquals("/content/dept-addons", s.pageParentPath);
        assertEquals("component-library", s.pageName);
        assertEquals(false, s.publishEnabled);
        assertEquals(false, s.schedule.enabled);
        assertEquals(WhereUsedMode.PUBLISHED, s.whereUsed);
        assertTrue(s.projects.isEmpty());
    }

    @Test
    void wrongShapesAreRefusedWithAMessage() {
        String[] bad = {"", "not json", "{\"projects\":{}}", "{\"projects\":[1]}", "{\"excludedGroups\":[{}]}", "{\"pageCap\":\"many\"}",
            "{\"whereUsed\":\"NEVER\"}", "{\"schedule\":[]}", "{\"projects\":[{\"name\":\"a\",\"contentRoots\":\"/content/a\"}]}"};
        for (final String json : bad) {
            assertThrows(SettingsJson.BadRequest.class, new Executable() {
                @Override
                public void execute() throws Throwable {
                    SettingsJson.parse(json);
                }
            }, json);
        }
    }

    @Test
    void aProjectWithoutChosenPathsGetsTheNamingConvention() throws Exception {
        InventorySettings s = SettingsJson.parse("{\"title\":\"T\",\"projects\":[{\"name\":\"acme\"},"
                + "{\"name\":\"beta\",\"contentRoots\":[\"/content/beta/us\",\"/content/beta/eu\"]}]}");
        ProjectSettings acme = s.projects.get(0);
        assertEquals(Collections.singletonList("/content/acme"), acme.contentRoots);
        assertEquals(Collections.singletonList("/content/dam/acme"), acme.damRoots);
        assertEquals(Collections.singletonList("/conf/acme"), acme.confRoots);
        ProjectSettings beta = s.projects.get(1);
        assertEquals(Arrays.asList("/content/beta/us", "/content/beta/eu"), beta.contentRoots, "chosen paths are kept, several allowed");
        assertEquals(Collections.singletonList("/content/dam/beta"), beta.damRoots, "only the empty kinds fall back");
        assertEquals(Collections.emptyList(), SettingsValidator.validate(s, ZoneOffset.UTC, Instant.parse("2026-11-22T10:00:00Z")));
    }

    @Test
    void nullsAndMissingPartsFallBackToTheDefaults() throws Exception {
        InventorySettings s = SettingsJson.parse("{\"title\":null,\"projects\":null,\"schedule\":null,\"excludedGroups\":null}");
        assertEquals("", s.title);
        assertTrue(s.projects.isEmpty());
        assertEquals(false, s.schedule.enabled);
        assertTrue(s.excludedGroups.isEmpty());
    }

    @Test
    void settingsTreeRoundTripKeepsEverythingIncludingProjectOrder() throws Exception {
        InventorySettings s = SettingsJson.parse(VALID);
        InventorySettings twoProjects = new InventorySettings(s.version, s.title, s.description, s.pageParentPath, s.pageName,
                Arrays.asList(ProjectSettings.defaultsFor("zeta"), ProjectSettings.defaultsFor("acme")), s.schedule, s.publishEnabled,
                s.excludedGroups, s.whereUsed, s.pageCap, s.maxRunMinutes);
        InventorySettings back = SettingsTree.of(twoProjects).toSettings();
        assertEquals(SettingsJson.toJson(twoProjects), SettingsJson.toJson(back));
        assertEquals("zeta", back.projects.get(0).name);
    }

    @Test
    void anEmptyTreeIsAnUnconfiguredInstance() {
        InventorySettings d = new SettingsTree(new java.util.HashMap<String, Object>(), new java.util.LinkedHashMap<String, java.util.Map<String, Object>>()).toSettings();
        assertEquals(0, d.version);
        assertEquals(Collections.emptyList(), d.excludedGroups, ".hidden is not stored: it is always left out");
        assertEquals(false, d.publishEnabled);
    }

    @Test
    void aDamagedTreeFallsBackInsteadOfFailing() {
        java.util.Map<String, Object> props = new java.util.HashMap<String, Object>();
        props.put("whereUsed", "GARBAGE");
        props.put("pageCap", "not a number");
        props.put("title", Long.valueOf(7));
        InventorySettings s = new SettingsTree(props, new java.util.LinkedHashMap<String, java.util.Map<String, Object>>()).toSettings();
        assertEquals(WhereUsedMode.PUBLISHED, s.whereUsed);
        assertEquals(InventorySettings.DEFAULT_PAGE_CAP, s.pageCap);
        assertEquals("Component Library", s.title);
    }

    @Test
    void theLibraryOptionsDefaultToHelpersHiddenAndAllThreeSections() throws Exception {
        InventorySettings s = SettingsJson.parse("{\"title\":\"T\"}");
        assertTrue(s.hideHelpers);
        assertEquals(Collections.emptyList(), s.hiddenComponents);
        assertEquals(Collections.emptyList(), s.hiddenSuperTypes);
        assertEquals(java.util.EnumSet.allOf(DetailSection.class), s.detailSections);
        InventorySettings nulls = SettingsJson.parse("{\"title\":\"T\",\"detailSections\":null,\"hiddenComponents\":null,\"hiddenSuperTypes\":null}");
        assertEquals(java.util.EnumSet.allOf(DetailSection.class), nulls.detailSections);
    }

    @Test
    void theLibraryOptionsAreParsedAndComeBackIdentically() throws Exception {
        String json = "{\"title\":\"T\",\"hideHelpers\":false,\"hiddenComponents\":[\"section\",\"content/spacer\"],"
                + "\"hiddenSuperTypes\":[\"layoutblock\"],\"detailSections\":[\"Tech\",\"business\"]}";
        InventorySettings s = SettingsJson.parse(json);
        assertEquals(false, s.hideHelpers);
        assertEquals(Arrays.asList("section", "content/spacer"), s.hiddenComponents);
        assertEquals(Arrays.asList("layoutblock"), s.hiddenSuperTypes);
        assertEquals(java.util.EnumSet.of(DetailSection.BUSINESS, DetailSection.TECH), s.detailSections);
        assertEquals(SettingsJson.toJson(s), SettingsJson.toJson(SettingsJson.parse(SettingsJson.toJson(s))));
        assertTrue(SettingsJson.toJson(s).contains("\"detailSections\":[\"business\",\"tech\"]"), SettingsJson.toJson(s));
    }

    @Test
    void anUnknownSectionIsRejected() {
        assertThrows(SettingsJson.BadRequest.class, new Executable() {
            @Override
            public void execute() throws Exception {
                SettingsJson.parse("{\"detailSections\":[\"business\",\"admin\"]}");
            }
        });
    }

    @Test
    void theLibraryOptionsSurviveTheRepositoryTree() throws Exception {
        InventorySettings s = SettingsJson.parse("{\"title\":\"T\",\"hideHelpers\":false,\"hiddenComponents\":[\"section\"],"
                + "\"hiddenSuperTypes\":[\"layoutblock\"],\"detailSections\":[\"authors\"],\"projects\":[{\"name\":\"acme\"}]}");
        InventorySettings back = SettingsTree.of(s).toSettings();
        assertEquals(false, back.hideHelpers);
        assertEquals(Arrays.asList("section"), back.hiddenComponents);
        assertEquals(Arrays.asList("layoutblock"), back.hiddenSuperTypes);
        assertEquals(java.util.EnumSet.of(DetailSection.AUTHORS), back.detailSections);
    }

    @Test
    void aTreeSavedBeforeTheOptionsExistedShowsAllSectionsAndHidesHelpers() {
        InventorySettings d = new SettingsTree(new java.util.HashMap<String, Object>(), new java.util.LinkedHashMap<String, java.util.Map<String, Object>>()).toSettings();
        assertTrue(d.hideHelpers);
        assertEquals(java.util.EnumSet.allOf(DetailSection.class), d.detailSections);
    }

    @Test
    void sectionNamesAreMatchedInAnyCaseAndOtherwiseNull() {
        assertEquals(DetailSection.TECH, DetailSection.of(" Tech "));
        assertEquals(null, DetailSection.of("admin"));
        assertEquals(null, DetailSection.of(null));
        assertEquals("authors", DetailSection.AUTHORS.key());
    }
}
